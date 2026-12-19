package com.example.carelink.service;

import com.example.carelink.dao.DispatchDAO;
import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Account;
import com.example.carelink.model.Delivery;
import com.example.carelink.model.DispatchLogRow;
import com.example.carelink.model.Notification;
import com.example.carelink.model.VolunteerAssignment;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public class DispatchService {

    private final DeliveryService deliveryService;
    private final AvailabilityService availabilityService;
    private final DispatchDAO dispatchDAO;
    private final ReliefEventPublisher eventPublisher;

    public DispatchService(DeliveryService deliveryService, AvailabilityService availabilityService,
                           DispatchDAO dispatchDAO, ReliefEventPublisher eventPublisher) {
        this.deliveryService = deliveryService;
        this.availabilityService = availabilityService;
        this.dispatchDAO = dispatchDAO;
        this.eventPublisher = eventPublisher;
    }

    public Delivery schedule(Account account, int allocationId) throws SQLException {
        Delivery delivery = deliveryService.schedule(account, allocationId);
        audit(account, delivery.getDeliveryId(), "SCHEDULE_PICKUP", "SUCCESS",
                "Pickup scheduled");
        eventPublisher.publish("DISPATCH_SCHEDULED", "DELIVERY",
                delivery.getDeliveryId(), "Pickup scheduled");
        return delivery;
    }

    public Delivery schedule(Account account, int allocationId, int volunteerId,
                             String from, String to) throws SQLException {
        if (volunteerId <= 0) {
            throw new IllegalArgumentException("Volunteer id must be positive.");
        }
        Delivery delivery = deliveryService.schedule(account, allocationId);
        if (from != null && to != null) {
            availabilityService.findCoveringSlot(account, volunteerId, from, to)
                    .ifPresent(slot -> {
                        try {
                            availabilityService.bookSlot(account, slot.getAvailabilityId());
                        } catch (SQLException e) {
                            throw new DispatchRuntimeException(e);
                        }
                    });
        }
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            try {
                dispatchDAO.insertAssignment(connection, delivery.getDeliveryId(), volunteerId,
                        "Scheduled volunteer pickup");
                dispatchDAO.insertHistory(connection, delivery.getDeliveryId(), "SCHEDULE_PICKUP",
                        account == null ? null : account.getAccountId(), "SUCCESS",
                        "Volunteer #" + volunteerId + " assigned");
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
        eventPublisher.publish("DISPATCH_SCHEDULED", "DELIVERY",
                delivery.getDeliveryId(), "Pickup scheduled");
        return delivery;
    }

    public Delivery confirmHandoff(Account account, int deliveryId) throws SQLException {
        Delivery delivery = deliveryService.handOff(account, deliveryId);
        dispatchDAO.updateAssignmentStatus(deliveryId, "COMPLETED");
        audit(account, deliveryId, "CONFIRM_HANDOFF", "SUCCESS", "Handoff confirmed");
        eventPublisher.publish("HANDOFF_CONFIRMED", "DELIVERY",
                deliveryId, "Handoff confirmed");
        return delivery;
    }

    public Delivery cancel(Account account, int deliveryId, String reason) throws SQLException {
        Delivery delivery = deliveryService.cancel(account, deliveryId, reason);
        dispatchDAO.updateAssignmentStatus(deliveryId, "CANCELLED");
        audit(account, deliveryId, "CANCEL_DISPATCH", "SUCCESS",
                reason == null || reason.isBlank() ? "Dispatch cancelled" : reason);
        eventPublisher.publish("DISPATCH_CANCELLED", "DELIVERY",
                deliveryId, reason == null ? "Dispatch cancelled" : reason);
        return delivery;
    }

    public Delivery cancel(Account account, int deliveryId) throws SQLException {
        return cancel(account, deliveryId, null);
    }

    public Delivery retry(Account account, int deliveryId) throws SQLException {
        Delivery delivery = deliveryService.retry(account, deliveryId);
        audit(account, deliveryId, "RETRY_DISPATCH", "SUCCESS", "Dispatch retried");
        eventPublisher.publish("DISPATCH_RETRIED", "DELIVERY",
                deliveryId, "Dispatch retried");
        return delivery;
    }

    public List<VolunteerAssignment> listAssignments(Account account, int deliveryId) throws SQLException {
        deliveryService.getById(account, deliveryId);
        return dispatchDAO.listAssignments(deliveryId);
    }

    public List<DispatchLogRow> getDispatchHistory(Account account) throws SQLException {
        PermissionService.requireCoordinator(account,
                "Only coordinators can view dispatch history.");
        return dispatchDAO.listHistory();
    }

    public List<Notification> getPartnerInbox(Account account, int partnerId) throws SQLException {
        PermissionService.requireCoordinator(account,
                "Only coordinators can view the partner inbox.");
        return dispatchDAO.listPartnerNotifications(partnerId);
    }

    private void audit(Account account, int deliveryId, String commandName,
                       String result, String details) throws SQLException {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            dispatchDAO.insertHistory(connection, deliveryId, commandName,
                    account == null ? null : account.getAccountId(), result, details);
        }
    }

    private static class DispatchRuntimeException extends RuntimeException {
        DispatchRuntimeException(SQLException cause) {
            super(cause);
        }
    }
}
