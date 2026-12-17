package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.ShortageAlert;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** Persistence operations for {@code shortage_alerts} and post-commit {@code relief_events}. */
public class ShortageAlertDAO {

    public int resolveOpenAlertsForRequestItem(Connection connection, int requestItemId) throws SQLException {
        String sql = """
                UPDATE shortage_alerts
                SET alert_status = 'RESOLVED'
                WHERE request_item_id = ?
                  AND alert_status = 'OPEN'
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, requestItemId);
            return statement.executeUpdate();
        }
    }

    public int insertOpenAlert(Connection connection, int requestItemId,
                               int availableQuantity, int requestedQuantity, int shortageQuantity)
            throws SQLException {
        if (requestedQuantity <= 0 || shortageQuantity <= 0 || availableQuantity < 0
                || shortageQuantity != requestedQuantity - availableQuantity) {
            throw new IllegalArgumentException("Invalid shortage quantities for request item " + requestItemId + ".");
        }
        String sql = """
                INSERT INTO shortage_alerts (
                    request_item_id,
                    available_quantity,
                    requested_quantity,
                    shortage_quantity,
                    alert_status
                ) VALUES (?, ?, ?, ?, 'OPEN')
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, requestItemId);
            statement.setInt(2, availableQuantity);
            statement.setInt(3, requestedQuantity);
            statement.setInt(4, shortageQuantity);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        }
        throw new SQLException("Could not save shortage alert.");
    }

    /** Records a shortage domain event in {@code relief_events} after the transaction commits. */
    public void insertShortageEvent(int alertId, String eventPayload) throws SQLException {
        String sql = """
                INSERT INTO relief_events (event_type, aggregate_type, aggregate_id, event_payload)
                VALUES ('SHORTAGE_DETECTED', 'SHORTAGE_ALERT', ?, ?)
                """;
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, alertId);
            statement.setString(2, eventPayload);
            statement.executeUpdate();
        }
    }

    public List<ShortageAlert> listOpenAlerts() throws SQLException {
        String sql = """
                SELECT alert_id,
                       request_item_id,
                       available_quantity,
                       requested_quantity,
                       shortage_quantity,
                       alert_status,
                       notification_id,
                       created_at
                FROM shortage_alerts
                WHERE alert_status = 'OPEN'
                ORDER BY alert_id DESC
                """;
        List<ShortageAlert> alerts = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                Object notifRaw = rs.getObject("notification_id");
                Integer notificationId = notifRaw == null ? null : ((Number) notifRaw).intValue();
                alerts.add(new ShortageAlert(
                        rs.getInt("alert_id"),
                        rs.getInt("request_item_id"),
                        rs.getInt("available_quantity"),
                        rs.getInt("requested_quantity"),
                        rs.getInt("shortage_quantity"),
                        rs.getString("alert_status"),
                        notificationId,
                        rs.getString("created_at")
                ));
            }
        }
        return alerts;
    }
}
