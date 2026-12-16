package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.AllocationReservationView;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
