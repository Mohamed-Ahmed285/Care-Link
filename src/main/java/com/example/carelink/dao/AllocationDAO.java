package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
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
}
