package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.SupplyItem;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class SupplyItemDAO {

    public void addItem(SupplyItem item) throws SQLException {
        String sql = """
                INSERT INTO supply_items (item_name, category, unit, description, is_active, requires_expiry)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, item.getItemName());
            statement.setString(2, item.getCategory());
            statement.setString(3, item.getUnit());
            statement.setString(4, item.getDescription());
            statement.setInt(5, item.isActive() ? 1 : 0);
            statement.setInt(6, item.requiresExpiry() ? 1 : 0);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    item.setItemId(keys.getInt(1));
                }
            }
        }
    }

    public void updateItem(SupplyItem item) throws SQLException {
        String sql = """
                UPDATE supply_items
                SET item_name = ?, category = ?, unit = ?, description = ?, is_active = ?, requires_expiry = ?
                WHERE item_id = ?
                """;
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, item.getItemName());
            statement.setString(2, item.getCategory());
            statement.setString(3, item.getUnit());
            statement.setString(4, item.getDescription());
            statement.setInt(5, item.isActive() ? 1 : 0);
            statement.setInt(6, item.requiresExpiry() ? 1 : 0);
            statement.setInt(7, item.getItemId());
            statement.executeUpdate();
        }
    }

    public List<String> getReferencingAreas(int itemId) throws SQLException {
        String sql = """
                SELECT
                    EXISTS (SELECT 1 FROM stock_lots WHERE item_id = ?) AS has_lots,
                    EXISTS (SELECT 1 FROM kit_components WHERE item_id = ?) AS has_kits,
                    EXISTS (SELECT 1 FROM request_items WHERE item_id = ?) AS has_requests
                """;
        List<String> areas = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, itemId);
            statement.setInt(2, itemId);
            statement.setInt(3, itemId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    if (result.getInt("has_lots") == 1) {
                        areas.add("stock lots");
                    }
                    if (result.getInt("has_kits") == 1) {
                        areas.add("aid kits");
                    }
                    if (result.getInt("has_requests") == 1) {
                        areas.add("assistance requests");
                    }
                }
            }
        }
        return areas;
    }

    public void deleteItem(int itemId) throws SQLException {
        String sql = "DELETE FROM supply_items WHERE item_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, itemId);
            statement.executeUpdate();
        }
    }

    public Optional<SupplyItem> getById(int itemId) throws SQLException {
        String sql = "SELECT * FROM supply_items WHERE item_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, itemId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(map(result));
                }
            }
        }
        return Optional.empty();
    }

    public Optional<SupplyItem> getByName(String itemName) throws SQLException {
        String sql = "SELECT * FROM supply_items WHERE item_name = ? COLLATE NOCASE LIMIT 1";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, itemName);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(map(result));
                }
            }
        }
        return Optional.empty();
    }

    public List<SupplyItem> getAllItems() throws SQLException {
        return queryList("SELECT * FROM supply_items ORDER BY item_name COLLATE NOCASE");
    }

    public List<SupplyItem> getActiveItems() throws SQLException {
        return queryList("SELECT * FROM supply_items WHERE is_active = 1 ORDER BY item_name COLLATE NOCASE");
    }

    private List<SupplyItem> queryList(String sql) throws SQLException {
        List<SupplyItem> items = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                items.add(map(result));
            }
        }
        return items;
    }

    private SupplyItem map(ResultSet result) throws SQLException {
        return new SupplyItem(
                result.getInt("item_id"),
                result.getString("item_name"),
                result.getString("category"),
                result.getString("unit"),
                result.getString("description"),
                result.getInt("is_active") == 1,
                result.getInt("requires_expiry") == 1
        );
    }
}
