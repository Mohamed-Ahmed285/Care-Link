package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.AidKit;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class AidKitDAO {

    public record RawComponentRow(int componentId, int parentKitId, Integer itemId, Integer subKitId, int quantity) {
    }

    public void addKit(AidKit kit) throws SQLException {
        String sql = "INSERT INTO aid_kits (kit_name, description, is_active) VALUES (?, ?, ?)";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, kit.getKitName());
            statement.setString(2, kit.getDescription());
            statement.setInt(3, kit.isActive() ? 1 : 0);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    kit.setKitId(keys.getInt(1));
                }
            }
        }
    }

    public void updateKit(AidKit kit) throws SQLException {
        String sql = "UPDATE aid_kits SET kit_name = ?, description = ?, is_active = ? WHERE kit_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, kit.getKitName());
            statement.setString(2, kit.getDescription());
            statement.setInt(3, kit.isActive() ? 1 : 0);
            statement.setInt(4, kit.getKitId());
            statement.executeUpdate();
        }
    }

    public List<String> getParentKitNamesUsingSubKit(int subKitId) throws SQLException {
        String sql = """
                SELECT DISTINCT p.kit_name
                FROM kit_components c
                JOIN aid_kits p ON p.kit_id = c.parent_kit_id
                WHERE c.sub_kit_id = ?
                ORDER BY p.kit_name COLLATE NOCASE
                """;
        List<String> parents = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, subKitId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    parents.add(result.getString("kit_name"));
                }
            }
        }
        return parents;
    }

    public void deleteKit(int kitId) throws SQLException {
        String sql = "DELETE FROM aid_kits WHERE kit_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, kitId);
            statement.executeUpdate();
        }
    }

    public Optional<AidKit> getById(int kitId) throws SQLException {
        String sql = "SELECT * FROM aid_kits WHERE kit_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, kitId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(mapKit(result));
                }
            }
        }
        return Optional.empty();
    }

    public Optional<AidKit> getByName(String kitName) throws SQLException {
        String sql = "SELECT * FROM aid_kits WHERE kit_name = ? COLLATE NOCASE LIMIT 1";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, kitName);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(mapKit(result));
                }
            }
        }
        return Optional.empty();
    }

    public List<AidKit> getAllKits() throws SQLException {
        List<AidKit> kits = new ArrayList<>();
        String sql = "SELECT * FROM aid_kits ORDER BY kit_id ASC";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                kits.add(mapKit(result));
            }
        }
        return kits;
    }

    public int addItemComponent(int parentKitId, int itemId, int quantity) throws SQLException {
        String sql = "INSERT INTO kit_components (parent_kit_id, item_id, sub_kit_id, quantity) VALUES (?, ?, NULL, ?)";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, parentKitId);
            statement.setInt(2, itemId);
            statement.setInt(3, quantity);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        }
        throw new SQLException("Failed to add item component to kit.");
    }

    public int addSubKitComponent(int parentKitId, int subKitId, int quantity) throws SQLException {
        String sql = "INSERT INTO kit_components (parent_kit_id, item_id, sub_kit_id, quantity) VALUES (?, NULL, ?, ?)";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, parentKitId);
            statement.setInt(2, subKitId);
            statement.setInt(3, quantity);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        }
        throw new SQLException("Failed to add sub-kit component to kit.");
    }

    public Optional<RawComponentRow> findExistingItemComponent(int parentKitId, int itemId) throws SQLException {
        String sql = "SELECT * FROM kit_components WHERE parent_kit_id = ? AND item_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, parentKitId);
            statement.setInt(2, itemId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(mapComponent(result));
                }
            }
        }
        return Optional.empty();
    }

    public Optional<RawComponentRow> findExistingSubKitComponent(int parentKitId, int subKitId) throws SQLException {
        String sql = "SELECT * FROM kit_components WHERE parent_kit_id = ? AND sub_kit_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, parentKitId);
            statement.setInt(2, subKitId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(mapComponent(result));
                }
            }
        }
        return Optional.empty();
    }

    public Optional<RawComponentRow> getComponentById(int componentId) throws SQLException {
        String sql = "SELECT * FROM kit_components WHERE component_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, componentId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(mapComponent(result));
                }
            }
        }
        return Optional.empty();
    }

    public void updateComponentQuantity(int componentId, int quantity) throws SQLException {
        String sql = "UPDATE kit_components SET quantity = ? WHERE component_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, quantity);
            statement.setInt(2, componentId);
            statement.executeUpdate();
        }
    }

    public void removeComponent(int componentId) throws SQLException {
        String sql = "DELETE FROM kit_components WHERE component_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, componentId);
            statement.executeUpdate();
        }
    }

    public List<RawComponentRow> getAllComponents() throws SQLException {
        String sql = "SELECT * FROM kit_components ORDER BY parent_kit_id ASC, component_id ASC";
        List<RawComponentRow> rows = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                rows.add(mapComponent(result));
            }
        }
        return rows;
    }

    private AidKit mapKit(ResultSet result) throws SQLException {
        return new AidKit(
                result.getInt("kit_id"),
                result.getString("kit_name"),
                result.getString("description"),
                result.getInt("is_active") == 1,
                result.getString("created_at")
        );
    }

    private RawComponentRow mapComponent(ResultSet result) throws SQLException {
        int rawItemId = result.getInt("item_id");
        Integer itemId = result.wasNull() ? null : rawItemId;
        int rawSubKitId = result.getInt("sub_kit_id");
        Integer subKitId = result.wasNull() ? null : rawSubKitId;
        return new RawComponentRow(
                result.getInt("component_id"),
                result.getInt("parent_kit_id"),
                itemId,
                subKitId,
                result.getInt("quantity")
        );
    }
}
