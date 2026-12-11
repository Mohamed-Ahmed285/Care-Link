
package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Optional;

public class PartnerImportDAO {

    public record ImportRow(int importId, String status) {
    }

    public int addImport(String sourceName, String externalId, String rawPayload) throws SQLException {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            return addImport(connection, sourceName, externalId, rawPayload);
        }
    }

    public int addImport(Connection connection, String sourceName, String externalId, String rawPayload) throws SQLException {
        String sql = """
                INSERT INTO partner_imports
                (source_name, external_id, raw_payload)
                VALUES (?, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql, PreparedStatement.RETURN_GENERATED_KEYS)) {

            statement.setString(1, sourceName);
            statement.setString(2, externalId);
            statement.setString(3, rawPayload);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        }
        throw new SQLException("Failed to create partner import.");
    }

    public Optional<ImportRow> findImport(String sourceName, String externalId) throws SQLException {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {return findImport(connection, sourceName, externalId);
        }
    }

    public Optional<ImportRow> findImport(Connection connection, String sourceName, String externalId) throws SQLException {

        String sql = """
                SELECT import_id, import_status
                FROM partner_imports
                WHERE source_name = ? AND external_id = ?
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, sourceName);
            statement.setString(2, externalId);

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(
                            new ImportRow(result.getInt("import_id"), result.getString("import_status"))
                    );
                }
            }
        }

        return Optional.empty();
    }

    public void reopenImport(int importId, String rawPayload) throws SQLException {

        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            reopenImport(connection, importId, rawPayload);
        }
    }

    public void reopenImport(Connection connection, int importId, String rawPayload) throws SQLException {

        String sql = """
                UPDATE partner_imports
                SET raw_payload = ?,
                    import_status = 'PENDING',
                    error_message = NULL,
                    partner_id = NULL
                WHERE import_id = ?
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, rawPayload);
            statement.setInt(2, importId);
            statement.executeUpdate();
        }
    }

    public void updateImportStatus(int importId, String status, Integer partnerId, String errorMessage) throws SQLException {

        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            updateImportStatus(connection, importId, status, partnerId, errorMessage);
        }
    }

    public void updateImportStatus(Connection connection, int importId, String status, Integer partnerId, String errorMessage) throws SQLException {

        String sql = """
                UPDATE partner_imports
                SET import_status = ?,
                    partner_id = ?,
                    error_message = ?
                WHERE import_id = ?
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status);

            if (partnerId == null) {
                statement.setNull(2, Types.INTEGER);
            } else {
                statement.setInt(2, partnerId);
            }

            statement.setString(3, errorMessage);
            statement.setInt(4, importId);

            statement.executeUpdate();
        }
    }

    public boolean importExists(String sourceName, String externalId) throws SQLException {
        return findImport(sourceName, externalId).isPresent();
    }
}
