package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Permission;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumSet;
import java.util.Set;

public class PermissionDAO {

    public Set<Permission> getPermissions(int accountId) throws SQLException {
        Set<Permission> permissions = EnumSet.noneOf(Permission.class);
        String sql = "SELECT permission FROM account_permissions WHERE account_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, accountId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    permissions.add(Permission.valueOf(result.getString("permission")));
                }
            }
        }
        return permissions;
    }

    public void grant(int accountId, Permission permission) throws SQLException {
        String sql = "INSERT OR IGNORE INTO account_permissions (account_id, permission) VALUES (?, ?)";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, accountId);
            statement.setString(2, permission.name());
            statement.executeUpdate();
        }
    }

    public void revoke(int accountId, Permission permission) throws SQLException {
        String sql = "DELETE FROM account_permissions WHERE account_id = ? AND permission = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, accountId);
            statement.setString(2, permission.name());
            statement.executeUpdate();
        }
    }
}
