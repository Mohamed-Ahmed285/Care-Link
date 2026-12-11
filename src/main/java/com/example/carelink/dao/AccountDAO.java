package com.example.carelink.dao;
import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Account;
import com.example.carelink.model.Role;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class AccountDAO {

    public void addAccount(Account account) throws SQLException {
        String sql = """
                INSERT INTO accounts
                (full_name, email, password, role, phone, is_active)
                VALUES (?, ?, ?, ?, ?, ?)
                """;

        try (Connection connection = DatabaseConnection.getInstance().getConnection();
        PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, account.getFullName());
            statement.setString(2, account.getEmail());
            statement.setString(3, account.getPassword());
            statement.setString(4, account.getRole().name());
            statement.setString(5, account.getPhone());
            statement.setInt(6, account.isActive() ? 1 : 0);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    account.setAccountId(keys.getInt(1));
                }
            }
        }
    }

    public Optional<Account> getAccountByEmail(String email) throws SQLException {
        String sql = """
                SELECT *
                FROM accounts
                WHERE email = ?
                """;
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    Account account = new Account(result.getInt("account_id"), result.getString("full_name"),
                            result.getString("email"), result.getString("password"),
                            Role.valueOf(result.getString("role")), result.getString("phone"),
                            result.getInt("is_active") == 1);
                    return Optional.of(account);
                }
            }
        }
        return Optional.empty();
    }
    public Optional<Account> getAccountById(int accountId) throws SQLException {
        String sql = """
            SELECT *
            FROM accounts
            WHERE account_id = ?
            """;

        try (Connection connection = DatabaseConnection.getInstance().getConnection();
        PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, accountId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    Account account = new Account(result.getInt("account_id"), result.getString("full_name"),
                            result.getString("email"), result.getString("password"),
                            Role.valueOf(result.getString("role")), result.getString("phone"),
                            result.getInt("is_active") == 1);
                    return Optional.of(account);
                }
            }
        }
        return Optional.empty();
    }

    public List<Account> getAllAccounts() throws SQLException {
        List<Account> accounts = new ArrayList<>();
        String sql = "SELECT * FROM accounts ORDER BY account_id";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                accounts.add(new Account(result.getInt("account_id"), result.getString("full_name"),
                        result.getString("email"), result.getString("password"),
                        Role.valueOf(result.getString("role")), result.getString("phone"),
                        result.getInt("is_active") == 1));
            }
        }
        return accounts;
    }

    public void setActive(int accountId, boolean active) throws SQLException {
        String sql = "UPDATE accounts SET is_active = ? WHERE account_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, active ? 1 : 0);
            statement.setInt(2, accountId);
            statement.executeUpdate();
        }
    }
}
