
package com.example.carelink.service;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.PartnerIntakeRecord;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public class JdbcRequestIntakeGateway implements RequestIntakeGateway {

    @Override
    public int submit(PartnerIntakeRecord record, int partnerId) throws SQLException {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {

            connection.setAutoCommit(false);
            try {
                int requestId = submit(connection, record, partnerId);
                connection.commit();
                return requestId;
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

    @Override
    public int submit(Connection connection, PartnerIntakeRecord record, int partnerId) throws SQLException {
        int itemId = findItemId(connection, record.getItemName());
        int requestId = insertRequest(connection, record, partnerId, itemId);

        if (itemId > 0) {
            insertItemLine(connection, requestId, itemId, record.getQuantity());
        }
        return requestId;
    }

    private int findItemId(Connection connection, String itemName) throws SQLException {
        String sql = """
                SELECT item_id
                FROM supply_items
                WHERE item_name = ? COLLATE NOCASE
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, itemName);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getInt(1) : -1;
            }
        }
    }

    private int insertRequest(Connection connection, PartnerIntakeRecord record, int partnerId, int itemId) throws SQLException {
        String details = record.getDetails();
        if (details == null) {
            details = "";
        }

        if (itemId <= 0) {
            details += " [Requested: " + record.getQuantity() + " " + record.getUnit()
                    + " of " + record.getItemName() + "]";
        }

        details += " [Source: " + record.getSourceName() + " "
                + record.getExternalId() + "]";

        String sql = """
                INSERT INTO assistance_requests
                (
                    requester_name,
                    requester_phone,
                    partner_id,
                    request_type,
                    urgency,
                    request_status,
                    address,
                    details,
                    requires_refrigeration
                )
                VALUES (?, ?, ?, ?, ?, 'PENDING', ?, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, record.getRequesterName());
            statement.setString(2, record.getRequesterPhone());
            statement.setInt(3, partnerId);
            statement.setString(4, record.getRequestType());
            statement.setInt(5, record.getUrgency());
            statement.setString(6, record.getAddress());
            statement.setString(7, details);
            statement.setInt(8, record.isRefrigerated() ? 1 : 0);
            statement.executeUpdate();

            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        }
        throw new SQLException("Could not save the assistance request.");
    }

    private void insertItemLine(Connection connection, int requestId, int itemId, int quantity) throws SQLException {

        String sql = """
                INSERT INTO request_items
                (request_id, item_id, requested_quantity)
                VALUES (?, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, requestId);
            statement.setInt(2, itemId);
            statement.setInt(3, quantity);
            statement.executeUpdate();
        }
    }
}
