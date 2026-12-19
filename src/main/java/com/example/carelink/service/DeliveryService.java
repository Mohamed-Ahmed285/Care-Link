package com.example.carelink.service;

import com.example.carelink.dao.AllocationDAO;
import com.example.carelink.dao.DeliveryDAO;
import com.example.carelink.dao.StockLotDAO;
import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Account;
import com.example.carelink.model.Delivery;
import com.example.carelink.model.DeliveryAction;
import com.example.carelink.model.Permission;
import com.example.carelink.model.StockReservation;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Coordinates delivery persistence, State-pattern lifecycle transitions,
 * and atomic stock consumption / reservation release.
 */
public class DeliveryService {

    private final DeliveryDAO deliveryDAO;
    private final AllocationDAO allocationDAO;
    private final StockLotDAO stockLotDAO;
    private final PermissionService permissions;

    public DeliveryService(DeliveryDAO deliveryDAO, AllocationDAO allocationDAO,
                           StockLotDAO stockLotDAO, PermissionService permissions) {
        this.deliveryDAO = deliveryDAO;
        this.allocationDAO = allocationDAO;
        this.stockLotDAO = stockLotDAO;
        this.permissions = permissions;
    }

    /** Schedules a new delivery for a {@code RESERVED} allocation inside a transaction. */
    public Delivery schedule(Account account, int allocationId) throws SQLException {
        permissions.requirePermission(account, Permission.DISPATCH,
                "Dispatch permission is required to schedule a delivery.");
        if (allocationId <= 0) {
            throw new IllegalArgumentException("Allocation id must be positive.");
        }

        return runInTransaction(connection -> {
            String status = allocationDAO.findAllocationStatus(connection, allocationId)
                    .orElseThrow(() -> new IllegalArgumentException("Allocation not found: " + allocationId));
            if (!"RESERVED".equals(status)) {
                throw new IllegalStateException(
                        "Only a RESERVED allocation can be scheduled for delivery (current status: " + status + ").");
            }
            if (deliveryDAO.findByAllocationId(connection, allocationId).isPresent()) {
                throw new IllegalStateException(
                        "A delivery is already scheduled for allocation " + allocationId + ".");
            }
            return deliveryDAO.insert(connection, new Delivery(allocationId));
        });
    }

    /**
     * Marks a scheduled delivery as picked up and consumes reserved stock once.
     * Subsequent pickups after a post-pickup failure and retry reuse the already-consumed stock.
     */
    public Delivery pickUp(Account account, int deliveryId) throws SQLException {
        permissions.requirePermission(account, Permission.DISPATCH,
                "Dispatch permission is required to confirm pickup.");
        return runInTransaction(connection -> {
            Delivery delivery = requireDelivery(connection, deliveryId);
            String allocationStatus = requireAllocationStatus(connection, delivery.getAllocationId());
            if (!"RESERVED".equals(allocationStatus)) {
                throw new IllegalStateException(
                        "Allocation is no longer active for pickup (status: " + allocationStatus + ").");
            }

            boolean alreadyPickedUp = delivery.hasBeenPickedUp();
            delivery.pickUp();

            if (!alreadyPickedUp) {
                List<StockReservation> reservations =
                        allocationDAO.findReservationsByAllocation(connection, delivery.getAllocationId());
                List<StockReservation> activeReservations = reservations.stream()
                        .filter(StockReservation::isActive)
                        .toList();
                if (activeReservations.isEmpty()) {
                    throw new IllegalStateException(
                            "No active stock reservations found for allocation " + delivery.getAllocationId() + ".");
                }
                for (StockReservation reservation : activeReservations) {
                    stockLotDAO.consumeQuantity(connection, reservation.lotId(), reservation.quantity());
                    allocationDAO.markReservationConsumed(connection, reservation.reservationId());
                }
            }

            deliveryDAO.update(connection, delivery);
            return delivery;
        });
    }

    /** Records a failed delivery attempt with a mandatory reason without modifying stock. */
    public Delivery fail(Account account, int deliveryId, String reason) throws SQLException {
        permissions.requirePermission(account, Permission.DISPATCH,
                "Dispatch permission is required to record a failed delivery.");
        return runInTransaction(connection -> {
            Delivery delivery = requireDelivery(connection, deliveryId);
            delivery.fail(reason);
            deliveryDAO.update(connection, delivery);
            return delivery;
        });
    }

    /** Retries a failed delivery, returning it to {@code SCHEDULED} without re-consuming stock. */
    public Delivery retry(Account account, int deliveryId) throws SQLException {
        permissions.requirePermission(account, Permission.DISPATCH,
                "Dispatch permission is required to retry a delivery.");
        return runInTransaction(connection -> {
            Delivery delivery = requireDelivery(connection, deliveryId);
            String allocationStatus = requireAllocationStatus(connection, delivery.getAllocationId());
            if (!"RESERVED".equals(allocationStatus)) {
                throw new IllegalStateException(
                        "Cannot retry a delivery whose allocation is " + allocationStatus + ".");
            }
            delivery.retry();
            deliveryDAO.update(connection, delivery);
            return delivery;
        });
    }

    /** Confirms final handoff and marks the parent allocation {@code COMPLETED}. */
    public Delivery handOff(Account account, int deliveryId) throws SQLException {
        permissions.requirePermission(account, Permission.DISPATCH,
                "Dispatch permission is required to confirm handoff.");
        return runInTransaction(connection -> {
            Delivery delivery = requireDelivery(connection, deliveryId);
            delivery.handOff();
            deliveryDAO.update(connection, delivery);
            allocationDAO.updateAllocationStatus(connection, delivery.getAllocationId(), "COMPLETED");
            allocationDAO.refreshRequestFulfillmentStatus(connection, delivery.getAllocationId());
            return delivery;
        });
    }

    /** Cancels a pre-pickup delivery, releases its active stock reservations, and cancels its allocation. */
    public Delivery cancel(Account account, int deliveryId, String reason) throws SQLException {
        permissions.requirePermission(account, Permission.DISPATCH,
                "Dispatch permission is required to cancel a delivery.");
        return runInTransaction(connection -> {
            Delivery delivery = requireDelivery(connection, deliveryId);
            String allocationStatus = requireAllocationStatus(connection, delivery.getAllocationId());
            if (!"RESERVED".equals(allocationStatus)) {
                throw new IllegalStateException("Delivery allocation is already " + allocationStatus + ".");
            }
            if (delivery.hasBeenPickedUp()) {
                throw new IllegalStateException(
                        "Cannot cancel a delivery after stock has already been picked up.");
            }
            delivery.cancel(reason);
            allocationDAO.releaseActiveReservations(connection, delivery.getAllocationId());
            allocationDAO.updateAllocationStatus(connection, delivery.getAllocationId(), "CANCELLED");
            deliveryDAO.update(connection, delivery);
            return delivery;
        });
    }

    public Delivery cancel(Account account, int deliveryId) throws SQLException {
        return cancel(account, deliveryId, null);
    }

    public Optional<Delivery> getById(Account account, int deliveryId) throws SQLException {
        permissions.requirePermission(account, Permission.DISPATCH,
                "Dispatch permission is required to view deliveries.");
        return deliveryDAO.findById(deliveryId);
    }

    public Optional<Delivery> getByAllocationId(Account account, int allocationId) throws SQLException {
        permissions.requirePermission(account, Permission.DISPATCH,
                "Dispatch permission is required to view deliveries.");
        return deliveryDAO.findByAllocationId(allocationId);
    }

    public List<Delivery> listAll(Account account) throws SQLException {
        permissions.requirePermission(account, Permission.DISPATCH,
                "Dispatch permission is required to view deliveries.");
        return deliveryDAO.listAll();
    }

    public Set<DeliveryAction> getAllowedActions(Account account, int deliveryId) throws SQLException {
        permissions.requirePermission(account, Permission.DISPATCH,
                "Dispatch permission is required to inspect delivery actions.");
        Delivery delivery = deliveryDAO.findById(deliveryId)
                .orElseThrow(() -> new IllegalArgumentException("Delivery not found: " + deliveryId));
        return delivery.allowedActions();
    }

    private Delivery requireDelivery(Connection connection, int deliveryId) throws SQLException {
        return deliveryDAO.findById(connection, deliveryId)
                .orElseThrow(() -> new IllegalArgumentException("Delivery not found: " + deliveryId));
    }

    private String requireAllocationStatus(Connection connection, int allocationId) throws SQLException {
        return allocationDAO.findAllocationStatus(connection, allocationId)
                .orElseThrow(() -> new IllegalStateException("Allocation not found: " + allocationId));
    }

    private <T> T runInTransaction(SqlTransaction<T> action) throws SQLException {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = action.execute(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            }
        }
    }

    @FunctionalInterface
    private interface SqlTransaction<T> {
        T execute(Connection connection) throws SQLException;
    }
}
