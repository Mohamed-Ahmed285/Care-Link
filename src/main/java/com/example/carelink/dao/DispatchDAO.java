package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.DispatchLogRow;
import com.example.carelink.model.Notification;
import com.example.carelink.model.VolunteerAssignment;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class DispatchDAO {

    public int insertAssignment(Connection connection, int deliveryId, int volunteerId, String notes)
            throws SQLException {
        String sql = """
                INSERT INTO volunteer_assignments (delivery_id, volunteer_id, assignment_status, notes)
                VALUES (?, ?, 'ASSIGNED', ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, deliveryId);
            statement.setInt(2, volunteerId);
            statement.setString(3, notes);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        }
        throw new SQLException("Could not save volunteer assignment.");
    }

    public void updateAssignmentStatus(Connection connection, int deliveryId, String status) throws SQLException {
        String sql = "UPDATE volunteer_assignments SET assignment_status = ? WHERE delivery_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status);
            statement.setInt(2, deliveryId);
            statement.executeUpdate();
        }
    }

    public void updateAssignmentStatus(int deliveryId, String status) throws SQLException {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            updateAssignmentStatus(connection, deliveryId, status);
        }
    }

    public void insertHistory(Connection connection, int deliveryId, String commandName,
                              Integer executedBy, String result, String details) throws SQLException {
        String sql = """
                INSERT INTO dispatch_history (delivery_id, command_name, executed_by, result, details)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, deliveryId);
            statement.setString(2, commandName);
            if (executedBy == null) statement.setNull(3, java.sql.Types.INTEGER);
            else statement.setInt(3, executedBy);
            statement.setString(4, result);
            statement.setString(5, details);
            statement.executeUpdate();
        }
    }

    public List<VolunteerAssignment> listAssignments(int deliveryId) throws SQLException {
        String sql = """
                SELECT assignment_id, delivery_id, volunteer_id, assigned_at,
                       assignment_status, notes
                FROM volunteer_assignments
                WHERE delivery_id = ?
                ORDER BY assigned_at DESC, assignment_id DESC
                """;
        List<VolunteerAssignment> assignments = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, deliveryId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    assignments.add(new VolunteerAssignment(
                            result.getInt("assignment_id"),
                            result.getInt("delivery_id"),
                            result.getInt("volunteer_id"),
                            result.getString("assigned_at"),
                            result.getString("assignment_status"),
                            result.getString("notes")));
                }
            }
        }
        return assignments;
    }

    public List<DispatchLogRow> listHistory() throws SQLException {
        String sql = """
                SELECT dh.dispatch_action_id, dh.delivery_id, dh.command_name,
                       COALESCE(a.full_name, 'System') AS executed_by_name,
                       dh.result, COALESCE(dh.details, '') AS details, dh.executed_at
                FROM dispatch_history dh
                LEFT JOIN accounts a ON a.account_id = dh.executed_by
                ORDER BY dh.dispatch_action_id DESC
                """;
        List<DispatchLogRow> history = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                history.add(new DispatchLogRow(
                        result.getInt("dispatch_action_id"),
                        result.getInt("delivery_id"),
                        result.getString("command_name"),
                        result.getString("executed_by_name"),
                        result.getString("result"),
                        result.getString("details"),
                        result.getString("executed_at")));
            }
        }
        return history;
    }

    public int insertNotification(Integer recipientAccountId, Integer partnerId,
                                   String notificationType, String message) throws SQLException {
        String sql = """
                INSERT INTO notifications (recipient_account_id, partner_id, notification_type, message)
                VALUES (?, ?, ?, ?)
                """;
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            if (recipientAccountId == null) statement.setNull(1, java.sql.Types.INTEGER);
            else statement.setInt(1, recipientAccountId);
            if (partnerId == null) statement.setNull(2, java.sql.Types.INTEGER);
            else statement.setInt(2, partnerId);
            statement.setString(3, notificationType);
            statement.setString(4, message);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) return keys.getInt(1);
            }
        }
        throw new SQLException("Could not save notification.");
    }

    public void insertReliefEvent(String eventType, String aggregateType, int aggregateId, String payload)
            throws SQLException {
        String sql = """
                INSERT INTO relief_events (event_type, aggregate_type, aggregate_id, event_payload)
                VALUES (?, ?, ?, ?)
                """;
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, eventType);
            statement.setString(2, aggregateType);
            statement.setInt(3, aggregateId);
            statement.setString(4, payload);
            statement.executeUpdate();
        }
    }

    public List<Notification> listPartnerNotifications(Integer partnerId) throws SQLException {
        String sql = """
                SELECT notification_id, recipient_account_id, partner_id, notification_type,
                       message, is_read, created_at
                FROM notifications
                WHERE partner_id = ?
                ORDER BY notification_id DESC
                """;
        List<Notification> notifications = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, partnerId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    Integer recipient = result.getObject("recipient_account_id") == null
                            ? null : result.getInt("recipient_account_id");
                    notifications.add(new Notification(
                            result.getInt("notification_id"), recipient,
                            result.getInt("partner_id"), result.getString("notification_type"),
                            result.getString("message"), result.getInt("is_read") == 1,
                            result.getString("created_at")));
                }
            }
        }
        return notifications;
    }
}
