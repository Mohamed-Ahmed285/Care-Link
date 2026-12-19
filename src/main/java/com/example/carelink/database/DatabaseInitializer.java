package com.example.carelink.database;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class DatabaseInitializer {

    public static final String FULL_SEED = "/database/seed.sql";
    public static final String MINIMAL_SEED = "/database/seed-minimal.sql";
    public static final String ACTIVE_SEED = MINIMAL_SEED;

    public static void initialize() {
        initialize(System.getProperty("carelink.seed.script", ACTIVE_SEED));
    }

    public static void initialize(String seedResource) {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            runScript(connection, "/database/schema.sql");
            ensureSupplyItemsRequiresExpiryColumn(connection);
            if (seedResource != null && !seedResource.isBlank()) {
                runScript(connection, seedResource);
            }
        } catch (SQLException | IOException e) {
            throw new IllegalStateException("Database initialization failed: " + e.getMessage(), e);
        }
    }

    private static void ensureSupplyItemsRequiresExpiryColumn(Connection connection) throws SQLException {
        boolean hasColumn = false;
        try (Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery("PRAGMA table_info(supply_items)")) {
            while (result.next()) {
                if ("requires_expiry".equalsIgnoreCase(result.getString("name"))) {
                    hasColumn = true;
                    break;
                }
            }
        }
        if (!hasColumn) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("ALTER TABLE supply_items ADD COLUMN requires_expiry "
                        + "INTEGER NOT NULL DEFAULT 0 CHECK (requires_expiry IN (0, 1))");
                statement.execute("""
                        UPDATE supply_items
                        SET requires_expiry = 1
                        WHERE item_name IN ('Chilled Chicken', 'Milk', 'Rice', 'Toothpaste', 'Hand Sanitizer')
                        """);
            }
        }
    }

    private static void runScript(Connection connection, String resource)
            throws IOException, SQLException {
        String script;
        try (InputStream input = DatabaseInitializer.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw new IOException(resource + " was not found in resources");
            }
            script = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        for (String sql : splitStatements(script)) {
            try (Statement statement = connection.createStatement()) {
                statement.execute(sql);
            } catch (SQLException e) {
                throw new SQLException("Failed in " + resource + ": " + sql + " -> " + e.getMessage(), e);
            }
        }
    }

    static List<String> splitStatements(String script) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inString = false;
        for (int i = 0; i < script.length(); i++) {
            char c = script.charAt(i);
            if (inString) {
                current.append(c);
                if (c == '\'') {
                    inString = false; // an escaped quote ('') re-opens on the next char
                }
                continue;
            }
            if (c == '\'') {
                inString = true;
                current.append(c);
            } else if (c == '-' && i + 1 < script.length() && script.charAt(i + 1) == '-') {
                while (i < script.length() && script.charAt(i) != '\n') {
                    i++;
                }
                current.append('\n');
            } else if (c == ';') {
                addIfNotBlank(statements, current);
            } else {
                current.append(c);
            }
        }
        addIfNotBlank(statements, current);
        return statements;
    }

    private static void addIfNotBlank(List<String> statements, StringBuilder current) {
        String sql = current.toString().trim();
        if (!sql.isEmpty()) {
            statements.add(sql);
        }
        current.setLength(0);
    }
}
