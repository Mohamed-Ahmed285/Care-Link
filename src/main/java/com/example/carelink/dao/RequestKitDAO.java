package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.RequestKitLine;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Persistence operations for {@code request_kits} and synced kit-expanded demand lines. */
public class RequestKitDAO {

    private static final String KIT_EXPANDED_MARKER = "KIT_EXPANDED";
    private static final String MANUAL_BASE_PREFIX = "MANUAL_BASE:";

    public void upsertKit(Connection connection, int requestId, int kitId, int additionalQuantity) throws SQLException {
        if (additionalQuantity <= 0) {
            throw new IllegalArgumentException("Kit quantity must be positive.");
        }
        String updateSql = """
                UPDATE request_kits
                SET kit_quantity = kit_quantity + ?
                WHERE request_id = ?
                  AND kit_id = ?
                """;
        try (PreparedStatement updateStmt = connection.prepareStatement(updateSql)) {
            updateStmt.setInt(1, additionalQuantity);
            updateStmt.setInt(2, requestId);
            updateStmt.setInt(3, kitId);
            if (updateStmt.executeUpdate() > 0) {
                return;
            }
        }
        String insertSql = "INSERT INTO request_kits (request_id, kit_id, kit_quantity) VALUES (?, ?, ?)";
        try (PreparedStatement insertStmt = connection.prepareStatement(insertSql)) {
            insertStmt.setInt(1, requestId);
            insertStmt.setInt(2, kitId);
            insertStmt.setInt(3, additionalQuantity);
            insertStmt.executeUpdate();
        }
    }

    public List<RequestKitLine> findByRequestId(int requestId) throws SQLException {
        String sql = """
                SELECT rk.request_kit_id, rk.request_id, rk.kit_id, ak.kit_name, rk.kit_quantity
                FROM request_kits rk
                JOIN aid_kits ak ON ak.kit_id = rk.kit_id
                WHERE rk.request_id = ?
                ORDER BY rk.request_kit_id ASC
                """;
        List<RequestKitLine> lines = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, requestId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    lines.add(map(rs));
                }
            }
        }
        return lines;
    }

    public Map<Integer, List<RequestKitLine>> findAllGroupedByRequest() throws SQLException {
        String sql = """
                SELECT rk.request_kit_id, rk.request_id, rk.kit_id, ak.kit_name, rk.kit_quantity
                FROM request_kits rk
                JOIN aid_kits ak ON ak.kit_id = rk.kit_id
                ORDER BY rk.request_id ASC, rk.request_kit_id ASC
                """;
        Map<Integer, List<RequestKitLine>> grouped = new LinkedHashMap<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                RequestKitLine line = map(rs);
                grouped.computeIfAbsent(line.requestId(), ignored -> new ArrayList<>()).add(line);
            }
        }
        return grouped;
    }

    /**
     * Returns kit lines for approved/partially-fulfilled requests that do not yet have any
     * allocation record, ensuring existing reservations preserve their original quantities.
     */
    public List<RequestKitLine> findUnallocatedApprovedRequestKits() throws SQLException {
        String sql = """
                SELECT rk.request_kit_id, rk.request_id, rk.kit_id, ak.kit_name, rk.kit_quantity
                FROM request_kits rk
                JOIN aid_kits ak ON ak.kit_id = rk.kit_id
                JOIN assistance_requests ar ON ar.request_id = rk.request_id
                WHERE ar.request_status IN ('APPROVED', 'PARTIALLY_FULFILLED')
                  AND NOT EXISTS (
                      SELECT 1
                      FROM allocations a
                      WHERE a.request_id = rk.request_id
                  )
                ORDER BY rk.request_id ASC, rk.request_kit_id ASC
                """;
        List<RequestKitLine> lines = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                lines.add(map(rs));
            }
        }
        return lines;
    }

    /**
     * Reconciles kit-expanded quantities into {@code request_items} while preserving any
     * manually requested quantities on overlapping items.
     */
    public void syncExpandedItems(Connection connection, int requestId, Map<Integer, Integer> expandedByItemId)
            throws SQLException {
        List<ExistingItemRow> existingRows = loadExistingItems(connection, requestId);
        Map<Integer, ExistingItemRow> byItemId = new LinkedHashMap<>();
        for (ExistingItemRow row : existingRows) {
            byItemId.put(row.itemId(), row);
        }

        for (ExistingItemRow row : existingRows) {
            int kitQty = Math.max(0, expandedByItemId.getOrDefault(row.itemId(), 0));
            String notes = row.notes();
            if (KIT_EXPANDED_MARKER.equals(notes)) {
                if (kitQty > 0) {
                    if (row.quantity() != kitQty) {
                        updateItem(connection, row.requestItemId(), kitQty, KIT_EXPANDED_MARKER);
                    }
                } else {
                    deleteItem(connection, row.requestItemId());
                }
            } else if (notes != null && notes.startsWith(MANUAL_BASE_PREFIX)) {
                int manualBase = Integer.parseInt(notes.substring(MANUAL_BASE_PREFIX.length()));
                if (kitQty > 0) {
                    int target = manualBase + kitQty;
                    if (row.quantity() != target) {
                        updateItem(connection, row.requestItemId(), target, notes);
                    }
                } else {
                    updateItem(connection, row.requestItemId(), manualBase, null);
                }
            } else if (kitQty > 0) {
                updateItem(connection, row.requestItemId(),
                        row.quantity() + kitQty, MANUAL_BASE_PREFIX + row.quantity());
            }
        }

        for (Map.Entry<Integer, Integer> entry : expandedByItemId.entrySet()) {
            int itemId = entry.getKey();
            int kitQty = entry.getValue();
            if (kitQty > 0 && !byItemId.containsKey(itemId)) {
                insertExpandedItem(connection, requestId, itemId, kitQty);
            }
        }
    }

    private List<ExistingItemRow> loadExistingItems(Connection connection, int requestId) throws SQLException {
        String sql = "SELECT request_item_id, item_id, requested_quantity, notes FROM request_items WHERE request_id = ?";
        List<ExistingItemRow> rows = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, requestId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    rows.add(new ExistingItemRow(
                            rs.getInt("request_item_id"),
                            rs.getInt("item_id"),
                            rs.getInt("requested_quantity"),
                            rs.getString("notes")
                    ));
                }
            }
        }
        return rows;
    }

    private void updateItem(Connection connection, int requestItemId, int quantity, String notes) throws SQLException {
        String sql = "UPDATE request_items SET requested_quantity = ?, notes = ? WHERE request_item_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, quantity);
            if (notes == null) {
                statement.setNull(2, Types.VARCHAR);
            } else {
                statement.setString(2, notes);
            }
            statement.setInt(3, requestItemId);
            statement.executeUpdate();
        }
    }

    private void deleteItem(Connection connection, int requestItemId) throws SQLException {
        String sql = "DELETE FROM request_items WHERE request_item_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, requestItemId);
            statement.executeUpdate();
        }
    }

    private void insertExpandedItem(Connection connection, int requestId, int itemId, int quantity)
            throws SQLException {
        String sql = """
                INSERT INTO request_items (request_id, item_id, requested_quantity, notes)
                SELECT ?, item_id, ?, ?
                FROM supply_items
                WHERE item_id = ? AND is_active = 1
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, requestId);
            statement.setInt(2, quantity);
            statement.setString(3, KIT_EXPANDED_MARKER);
            statement.setInt(4, itemId);
            if (statement.executeUpdate() == 0) {
                throw new IllegalArgumentException("Kit references an inactive or missing catalog item (#" + itemId + ").");
            }
        }
    }

    private static RequestKitLine map(ResultSet rs) throws SQLException {
        return new RequestKitLine(
                rs.getInt("request_kit_id"),
                rs.getInt("request_id"),
                rs.getInt("kit_id"),
                rs.getString("kit_name"),
                rs.getInt("kit_quantity")
        );
    }

    private record ExistingItemRow(int requestItemId, int itemId, int quantity, String notes) {
    }
}
