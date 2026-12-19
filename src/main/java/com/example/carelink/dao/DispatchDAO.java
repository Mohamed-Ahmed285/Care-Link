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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class DispatchDAO {

    public record DeliveryContext(int deliveryId, int requestId, Integer partnerId, String requesterName) {
    }

    public record TimeWindow(String startTime, String endTime) {
    }

    public record PartnerNotificationRow(
            int notificationId,
            int partnerId,
            String partnerName,
            String notificationType,
            String message,
            boolean read,
            String createdAt) {
    }

    public record OpenShortageRow(
            int alertId,
            int requestId,
            String requesterName,
            String itemName,
            int requestedQuantity,
            int availableQuantity,
            int shortageQuantity,
            String alertStatus,
            String createdAt) {
    }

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

    public int insertReliefEvent(String eventType, String aggregateType, int aggregateId, String payload)
            throws SQLException {
        String sql = """
                INSERT INTO relief_events (event_type, aggregate_type, aggregate_id, event_payload, published_at)
                VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)
                """;
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, eventType);
            statement.setString(2, aggregateType);
            statement.setInt(3, aggregateId);
            statement.setString(4, payload);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        }
        return 0;
    }

    public Optional<DeliveryContext> findDeliveryContext(int deliveryId) throws SQLException {
        String sql = """
                SELECT d.delivery_id,
                       ar.request_id,
                       ar.partner_id,
                       ar.requester_name
                FROM deliveries d
                JOIN allocations a ON a.allocation_id = d.allocation_id
                JOIN assistance_requests ar ON ar.request_id = a.request_id
                WHERE d.delivery_id = ?
                """;
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, deliveryId);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    Object rawPartner = rs.getObject("partner_id");
                    Integer partnerId = rawPartner == null ? null : ((Number) rawPartner).intValue();
                    return Optional.of(new DeliveryContext(
                            rs.getInt("delivery_id"),
                            rs.getInt("request_id"),
                            partnerId,
                            rs.getString("requester_name")));
                }
            }
        }
        return Optional.empty();
    }

    public Optional<Integer> findPartnerIdByRequestId(int requestId) throws SQLException {
        String sql = "SELECT partner_id FROM assistance_requests WHERE request_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, requestId);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    Object raw = rs.getObject("partner_id");
                    if (raw != null) {
                        return Optional.of(((Number) raw).intValue());
                    }
                }
            }
        }
        return Optional.empty();
    }

    public Map<Integer, String> getAssignedVolunteerNamesByDelivery() throws SQLException {
        String sql = """
                SELECT va.delivery_id, a.full_name
                FROM volunteer_assignments va
                JOIN volunteers v ON v.volunteer_id = va.volunteer_id
                JOIN accounts a ON a.account_id = v.account_id
                ORDER BY CASE va.assignment_status
                             WHEN 'ASSIGNED' THEN 0
                             WHEN 'COMPLETED' THEN 1
                             ELSE 2
                         END,
                         va.assignment_id DESC
                """;
        Map<Integer, String> names = new LinkedHashMap<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                names.putIfAbsent(rs.getInt("delivery_id"), rs.getString("full_name"));
            }
        }
        return names;
    }

    public Map<Integer, String> getAllocationStatusesByDelivery() throws SQLException {
        String sql = """
                SELECT d.delivery_id, a.allocation_status
                FROM deliveries d
                JOIN allocations a ON a.allocation_id = d.allocation_id
                """;
        Map<Integer, String> statuses = new LinkedHashMap<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                statuses.put(rs.getInt("delivery_id"), rs.getString("allocation_status"));
            }
        }
        return statuses;
    }

    public Optional<TimeWindow> findNextAvailableSlotWindow() throws SQLException {
        String sql = """
                SELECT s.start_time, s.end_time
                FROM availability_slots s
                JOIN volunteers v ON v.volunteer_id = s.volunteer_id
                JOIN accounts a ON a.account_id = v.account_id
                WHERE a.is_active = 1
                  AND s.availability_status = 'AVAILABLE'
                ORDER BY s.start_time ASC
                LIMIT 1
                """;
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            if (rs.next()) {
                return Optional.of(new TimeWindow(rs.getString("start_time"), rs.getString("end_time")));
            }
        }
        return Optional.empty();
    }

    public List<PartnerNotificationRow> listAllPartnerNotifications(Integer filterPartnerId) throws SQLException {
        String sql = """
                SELECT n.notification_id,
                       n.partner_id,
                       COALESCE(p.partner_name, 'Partner #' || n.partner_id) AS partner_name,
                       n.notification_type,
                       n.message,
                       n.is_read,
                       n.created_at
                FROM notifications n
                LEFT JOIN partners p ON p.partner_id = n.partner_id
                WHERE n.partner_id IS NOT NULL
                """ + (filterPartnerId != null ? " AND n.partner_id = ?\n" : "") + """
                ORDER BY n.notification_id DESC
                """;
        List<PartnerNotificationRow> rows = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            if (filterPartnerId != null) {
                statement.setInt(1, filterPartnerId);
            }
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    rows.add(new PartnerNotificationRow(
                            rs.getInt("notification_id"),
                            rs.getInt("partner_id"),
                            rs.getString("partner_name"),
                            rs.getString("notification_type"),
                            rs.getString("message"),
                            rs.getInt("is_read") == 1,
                            rs.getString("created_at")));
                }
            }
        }
        return rows;
    }

    public List<OpenShortageRow> listOpenShortageDetails() throws SQLException {
        String sql = """
                SELECT sa.alert_id,
                       ar.request_id,
                       ar.requester_name,
                       si.item_name,
                       sa.requested_quantity,
                       sa.available_quantity,
                       sa.shortage_quantity,
                       sa.alert_status,
                       sa.created_at
                FROM shortage_alerts sa
                JOIN request_items ri ON ri.request_item_id = sa.request_item_id
                JOIN assistance_requests ar ON ar.request_id = ri.request_id
                JOIN supply_items si ON si.item_id = ri.item_id
                WHERE sa.alert_status = 'OPEN'
                ORDER BY sa.alert_id DESC
                """;
        List<OpenShortageRow> rows = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                rows.add(new OpenShortageRow(
                        rs.getInt("alert_id"),
                        rs.getInt("request_id"),
                        rs.getString("requester_name"),
                        rs.getString("item_name"),
                        rs.getInt("requested_quantity"),
                        rs.getInt("available_quantity"),
                        rs.getInt("shortage_quantity"),
                        rs.getString("alert_status"),
                        rs.getString("created_at")));
            }
        }
        return rows;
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
