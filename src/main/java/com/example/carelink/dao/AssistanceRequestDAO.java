package com.example.carelink.dao;

import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.RequestLine;
import com.example.carelink.model.RequestType;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

public class AssistanceRequestDAO {
    private static final String SELECT = """
            SELECT ar.*, p.partner_name
            FROM assistance_requests ar LEFT JOIN partners p ON p.partner_id = ar.partner_id
            """;

    public List<AssistanceRequest> list(Connection connection, boolean approvedOnly) throws SQLException {
        String filter = approvedOnly
                ? "WHERE ar.request_status IN ('APPROVED', 'PARTIALLY_FULFILLED') " : "";
        try (PreparedStatement statement = connection.prepareStatement(SELECT + filter
                + "ORDER BY ar.created_at, ar.request_id");
             ResultSet rows = statement.executeQuery()) {
            List<AssistanceRequest> requests = new ArrayList<>();
            while (rows.next()) {
                requests.add(read(connection, rows));
            }
            return requests;
        }
    }

    public AssistanceRequest find(Connection connection, int id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SELECT + "WHERE ar.request_id = ?")) {
            statement.setInt(1, id);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    throw new IllegalArgumentException("Request no longer exists.");
                }
                return read(connection, row);
            }
        }
    }

    private AssistanceRequest read(Connection connection, ResultSet row) throws SQLException {
        int id = row.getInt("request_id");
        Integer partnerId = row.getInt("partner_id");
        if (row.wasNull()) {
            partnerId = null;
        }
        return new AssistanceRequest(id, row.getString("requester_name"), row.getString("requester_phone"),
                row.getString("address"), partnerId, row.getString("partner_name"),
                RequestType.valueOf(row.getString("request_type")), row.getInt("urgency"),
                row.getBoolean("requires_refrigeration"), row.getString("details"),
                AssistanceRequest.Status.valueOf(row.getString("request_status")),
                row.getString("rejection_reason"), row.getString("created_at"), lines(connection, id));
    }

    private List<RequestLine> lines(Connection connection, int requestId) throws SQLException {
        String sql = """
                SELECT ri.*, si.item_name FROM request_items ri
                JOIN supply_items si ON si.item_id = ri.item_id
                WHERE ri.request_id = ? ORDER BY ri.request_item_id
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, requestId);
            try (ResultSet rows = statement.executeQuery()) {
                List<RequestLine> lines = new ArrayList<>();
                while (rows.next()) {
                    lines.add(new RequestLine(rows.getInt("request_item_id"), requestId, rows.getInt("item_id"),
                            rows.getString("item_name"), rows.getInt("requested_quantity")));
                }
                return lines;
            }
        }
    }

    public int insert(Connection connection, AssistanceRequest request) throws SQLException {
        String sql = """
                INSERT INTO assistance_requests (requester_name, requester_phone, address, partner_id,
                    request_type, urgency, requires_refrigeration, details)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, request.requester());
            statement.setString(2, request.phone());
            statement.setString(3, request.address());
            if (request.partnerId() == null) {
                statement.setNull(4, Types.INTEGER);
            } else {
                statement.setInt(4, request.partnerId());
            }
            statement.setString(5, request.type().name());
            statement.setInt(6, request.urgency());
            statement.setBoolean(7, request.refrigerated());
            statement.setString(8, request.details());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        }
        throw new SQLException("Could not save the assistance request.");
    }

    public void addLine(Connection connection, int requestId, int itemId, int quantity) throws SQLException {
        String sql = """
                INSERT INTO request_items (request_id, item_id, requested_quantity)
                SELECT ?, item_id, ? FROM supply_items WHERE item_id = ? AND is_active = 1
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, requestId);
            statement.setInt(2, quantity);
            statement.setInt(3, itemId);
            if (statement.executeUpdate() == 0) {
                throw new IllegalArgumentException("Select an active catalog item.");
            }
        }
    }

    public void saveDecision(Connection connection, int id, int reviewer, String reason) throws SQLException {
        String sql = """
                UPDATE assistance_requests
                SET request_status = ?, rejection_reason = ?, reviewed_by = ?, reviewed_at = CURRENT_TIMESTAMP
                WHERE request_id = ? AND request_status IN ('PENDING', 'UNDER_REVIEW', 'REJECTED')
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, reason == null ? "APPROVED" : "REJECTED");
            statement.setString(2, reason);
            statement.setInt(3, reviewer);
            statement.setInt(4, id);
            if (statement.executeUpdate() == 0) {
                throw new IllegalStateException("This request is no longer open for review.");
            }
        }
    }

    public void recordCheck(Connection connection, int id, int reviewer, String check, String reason)
            throws SQLException {
        String sql = """
                INSERT INTO request_verifications (request_id, checked_by, check_name, result, reason)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            statement.setInt(2, reviewer);
            statement.setString(3, check);
            statement.setString(4, reason == null ? "PASSED" : "FAILED");
            statement.setString(5, reason);
            statement.executeUpdate();
        }
    }
}
