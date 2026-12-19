package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.AllocationReservationView;
import com.example.carelink.model.StockReservation;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Persistence operations for applied allocation plans and stock reservations. */
public class AllocationDAO {

    public Map<Integer, Integer> getReservedOrConsumedByRequestItem() throws SQLException {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            return getReservedOrConsumedByRequestItem(connection);
        }
    }

    /**
     * Returns quantities already committed to delivery for each request item.
     * Released reservations no longer count against demand.
     */
    public Map<Integer, Integer> getReservedOrConsumedByRequestItem(Connection connection) throws SQLException {
        String sql = """
                SELECT plan_line.request_item_id, COALESCE(SUM(reservation.quantity), 0) AS committed_quantity
                FROM allocation_plan_lines plan_line
                JOIN allocations allocation ON allocation.plan_id = plan_line.plan_id
                JOIN stock_reservations reservation
                  ON reservation.allocation_id = allocation.allocation_id
                 AND reservation.lot_id = plan_line.lot_id
                WHERE reservation.reservation_status IN ('ACTIVE', 'CONSUMED')
                GROUP BY plan_line.request_item_id
                """;
        Map<Integer, Integer> committed = new LinkedHashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                committed.put(rows.getInt("request_item_id"), rows.getInt("committed_quantity"));
            }
        }
        return committed;
    }

    public int insertAppliedPlan(Connection connection, int requestId, String policyName, int createdBy)
            throws SQLException {
        String sql = """
                INSERT INTO allocation_plans (request_id, policy_name, plan_status, created_by)
                VALUES (?, ?, 'APPLIED', ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, requestId);
            statement.setString(2, policyName);
            statement.setInt(3, createdBy);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        }
        throw new SQLException("Could not save the allocation plan.");
    }

    public void insertPlanLine(Connection connection, int planId, int requestItemId, int lotId, int quantity)
            throws SQLException {
        String sql = """
                INSERT INTO allocation_plan_lines (plan_id, request_item_id, lot_id, allocated_quantity)
                VALUES (?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, planId);
            statement.setInt(2, requestItemId);
            statement.setInt(3, lotId);
            statement.setInt(4, quantity);
            statement.executeUpdate();
        }
    }

    public int insertReservedAllocation(Connection connection, int requestId, int planId, String policyName)
            throws SQLException {
        String sql = """
                INSERT INTO allocations (request_id, plan_id, policy_name, allocation_status)
                VALUES (?, ?, ?, 'RESERVED')
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, requestId);
            statement.setInt(2, planId);
            statement.setString(3, policyName);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        }
        throw new SQLException("Could not save the reserved allocation.");
    }

    public void insertActiveReservation(Connection connection, int allocationId, int lotId, int quantity)
            throws SQLException {
        String sql = """
                INSERT INTO stock_reservations (allocation_id, lot_id, quantity, reservation_status)
                VALUES (?, ?, ?, 'ACTIVE')
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, allocationId);
            statement.setInt(2, lotId);
            statement.setInt(3, quantity);
            statement.executeUpdate();
        }
    }

    public Optional<String> findAllocationStatus(Connection connection, int allocationId) throws SQLException {
        String sql = "SELECT allocation_status FROM allocations WHERE allocation_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, allocationId);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(rs.getString("allocation_status"));
                }
            }
        }
        return Optional.empty();
    }

    public List<StockReservation> findReservationsByAllocation(Connection connection, int allocationId)
            throws SQLException {
        String sql = """
                SELECT reservation_id,
                       allocation_id,
                       lot_id,
                       quantity,
                       reservation_status,
                       reserved_at,
                       released_at
                FROM stock_reservations
                WHERE allocation_id = ?
                ORDER BY reservation_id ASC
                """;
        List<StockReservation> reservations = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, allocationId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    reservations.add(new StockReservation(
                            rs.getInt("reservation_id"),
                            rs.getInt("allocation_id"),
                            rs.getInt("lot_id"),
                            rs.getInt("quantity"),
                            rs.getString("reservation_status"),
                            rs.getString("reserved_at"),
                            rs.getString("released_at")
                    ));
                }
            }
        }
        return reservations;
    }

    public void markReservationConsumed(Connection connection, int reservationId) throws SQLException {
        String sql = """
                UPDATE stock_reservations
                SET reservation_status = 'CONSUMED'
                WHERE reservation_id = ?
                  AND reservation_status = 'ACTIVE'
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, reservationId);
            if (statement.executeUpdate() == 0) {
                throw new IllegalStateException("Reservation #" + reservationId + " is no longer ACTIVE.");
            }
        }
    }

    public int releaseActiveReservations(Connection connection, int allocationId) throws SQLException {
        String sql = """
                UPDATE stock_reservations
                SET reservation_status = 'RELEASED',
                    released_at = CURRENT_TIMESTAMP
                WHERE allocation_id = ?
                  AND reservation_status = 'ACTIVE'
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, allocationId);
            return statement.executeUpdate();
        }
    }

    public void updateAllocationStatus(Connection connection, int allocationId, String status) throws SQLException {
        String sql = "UPDATE allocations SET allocation_status = ? WHERE allocation_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status);
            statement.setInt(2, allocationId);
            if (statement.executeUpdate() == 0) {
                throw new IllegalArgumentException("Allocation not found: " + allocationId);
            }
        }
    }

    /**
     * Recalculates the parent request's fulfillment status after an allocation completes handoff:
     * marks the request {@code FULFILLED} when every item's delivered quantity meets its requested quantity,
     * or {@code PARTIALLY_FULFILLED} when at least one unit has been delivered.
     */
    public void refreshRequestFulfillmentStatus(Connection connection, int allocationId) throws SQLException {
        Integer requestId = null;
        try (PreparedStatement findReq = connection.prepareStatement(
                "SELECT request_id FROM allocations WHERE allocation_id = ?")) {
            findReq.setInt(1, allocationId);
            try (ResultSet rs = findReq.executeQuery()) {
                if (rs.next()) {
                    requestId = rs.getInt("request_id");
                }
            }
        }
        if (requestId == null) {
            return;
        }

        String summarySql = """
                SELECT ri.requested_quantity,
                       COALESCE(SUM(CASE WHEN a.allocation_status = 'COMPLETED'
                                         THEN apl.allocated_quantity ELSE 0 END), 0) AS delivered_quantity
                FROM request_items ri
                LEFT JOIN allocation_plan_lines apl ON apl.request_item_id = ri.request_item_id
                LEFT JOIN allocations a ON a.plan_id = apl.plan_id
                WHERE ri.request_id = ?
                GROUP BY ri.request_item_id, ri.requested_quantity
                """;
        boolean hasItems = false;
        boolean allFulfilled = true;
        boolean anyDelivered = false;
        try (PreparedStatement summaryStmt = connection.prepareStatement(summarySql)) {
            summaryStmt.setInt(1, requestId);
            try (ResultSet rs = summaryStmt.executeQuery()) {
                while (rs.next()) {
                    hasItems = true;
                    int requested = rs.getInt("requested_quantity");
                    int delivered = rs.getInt("delivered_quantity");
                    if (delivered > 0) {
                        anyDelivered = true;
                    }
                    if (delivered < requested) {
                        allFulfilled = false;
                    }
                }
            }
        }
        if (!hasItems || !anyDelivered) {
            return;
        }

        String nextStatus = allFulfilled ? "FULFILLED" : "PARTIALLY_FULFILLED";
        String updateSql = """
                UPDATE assistance_requests
                SET request_status = ?
                WHERE request_id = ?
                  AND request_status IN ('APPROVED', 'PARTIALLY_FULFILLED')
                """;
        try (PreparedStatement updateStmt = connection.prepareStatement(updateSql)) {
            updateStmt.setString(1, nextStatus);
            updateStmt.setInt(2, requestId);
            updateStmt.executeUpdate();
        }
    }

    public boolean hasDelivery(Connection connection, int allocationId) throws SQLException {
        String sql = "SELECT 1 FROM deliveries WHERE allocation_id = ? LIMIT 1";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, allocationId);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Returns persisted lot-level reservations joined with request, item, lot, and delivery state. */
    public List<AllocationReservationView> listAppliedAllocations() throws SQLException {
        String sql = """
                SELECT a.allocation_id,
                       ap.plan_id,
                       ar.request_id,
                       ar.requester_name,
                       ar.urgency,
                       a.policy_name,
                       si.item_name,
                       ri.requested_quantity,
                       sr.quantity AS allocated_quantity,
                       sr.lot_id,
                       sl.expiry_date,
                       sr.reservation_status,
                       COALESCE(d.current_state, 'NOT_SCHEDULED') AS delivery_state,
                       sr.reserved_at
                FROM stock_reservations sr
                JOIN allocations a ON a.allocation_id = sr.allocation_id
                JOIN allocation_plans ap ON ap.plan_id = a.plan_id
                JOIN allocation_plan_lines apl
                  ON apl.plan_id = ap.plan_id
                 AND apl.lot_id = sr.lot_id
                JOIN request_items ri ON ri.request_item_id = apl.request_item_id
                JOIN supply_items si ON si.item_id = ri.item_id
                JOIN assistance_requests ar ON ar.request_id = a.request_id
                JOIN stock_lots sl ON sl.lot_id = sr.lot_id
                LEFT JOIN deliveries d ON d.allocation_id = a.allocation_id
                ORDER BY a.allocation_id DESC, sr.reservation_id ASC
                """;
        List<AllocationReservationView> rows = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                rows.add(new AllocationReservationView(
                        rs.getInt("allocation_id"),
                        rs.getInt("plan_id"),
                        rs.getInt("request_id"),
                        rs.getString("requester_name"),
                        rs.getInt("urgency"),
                        rs.getString("policy_name"),
                        rs.getString("item_name"),
                        rs.getInt("requested_quantity"),
                        rs.getInt("allocated_quantity"),
                        rs.getInt("lot_id"),
                        rs.getString("expiry_date"),
                        rs.getString("reservation_status"),
                        rs.getString("delivery_state"),
                        rs.getString("reserved_at")
                ));
            }
        }
        return rows;
    }
}
