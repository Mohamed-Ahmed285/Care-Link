package com.example.carelink.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class DatabaseConnection {

    public static final String DEFAULT_URL = "jdbc:sqlite:carelink.db";

    private static final DatabaseConnection INSTANCE = new DatabaseConnection();
    private DatabaseConnection() {
    }
    public static DatabaseConnection getInstance() {
        return INSTANCE;
    }
    public static String url() {
        return System.getProperty("carelink.db.url", DEFAULT_URL);
    }

    // Creates a new connection with foreign keys enabled.
    public Connection getConnection() throws SQLException {
        Connection connection = DriverManager.getConnection(url());
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        return connection;
    }
}
