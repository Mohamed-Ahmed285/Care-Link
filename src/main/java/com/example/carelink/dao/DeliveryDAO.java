package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Delivery;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Persistence operations for the {@code deliveries} table. */
public class DeliveryDAO {

    private static final String SELECT_COLUMNS = """
            SELECT delivery_id,
                   allocation_id,
                   current_state,
                   scheduled_at,
                   picked_up_at,
                   handed_off_at,
                   last_updated_at,
                   failure_reason
            FROM deliveries
            """;

    public Delivery insert(Connection connection, Delivery delivery) throws SQLException {
        String sql = """
                INSERT INTO deliveries (
                    allocation_id,
                    current_state,
                    scheduled_at,
                    picked_up_at,
                    handed_off_at,
                    last_updated_at,
                    failure_reason
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, delivery.getAllocationId());
            statement.setString(2, delivery.getStateCode());
            statement.setString(3, delivery.getScheduledAt());
            statement.setString(4, delivery.getPickedUpAt());
            statement.setString(5, delivery.getHandedOffAt());
            statement.setString(6, delivery.getLastUpdatedAt());
            statement.setString(7, delivery.getFailureReason());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    int deliveryId = keys.getInt(1);
                    return new Delivery(
                            deliveryId,
                            delivery.getAllocationId(),
                            delivery.getStateCode(),
                            delivery.getScheduledAt(),
                            delivery.getPickedUpAt(),
                            delivery.getHandedOffAt(),
                            delivery.getLastUpdatedAt(),
                            delivery.getFailureReason()
                    );
                }
            }
        }
        throw new SQLException("Could not save delivery.");
    }

    public Optional<Delivery> findById(int deliveryId) throws SQLException {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            return findById(connection, deliveryId);
        }
    }

    public Optional<Delivery> findById(Connection connection, int deliveryId) throws SQLException {
        String sql = SELECT_COLUMNS + " WHERE delivery_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, deliveryId);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(map(rs));
                }
            }
        }
        return Optional.empty();
    }

    public Optional<Delivery> findByAllocationId(int allocationId) throws SQLException {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            return findByAllocationId(connection, allocationId);
        }
    }

    public Optional<Delivery> findByAllocationId(Connection connection, int allocationId) throws SQLException {
        String sql = SELECT_COLUMNS + " WHERE allocation_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, allocationId);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(map(rs));
                }
            }
        }
        return Optional.empty();
    }

    public List<Delivery> listAll() throws SQLException {
        String sql = SELECT_COLUMNS + " ORDER BY delivery_id DESC";
        List<Delivery> deliveries = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                deliveries.add(map(rs));
            }
        }
        return deliveries;
    }

    public void update(Connection connection, Delivery delivery) throws SQLException {
        String sql = """
                UPDATE deliveries
                SET current_state = ?,
                    scheduled_at = ?,
                    picked_up_at = ?,
                    handed_off_at = ?,
                    last_updated_at = ?,
                    failure_reason = ?
                WHERE delivery_id = ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, delivery.getStateCode());
            statement.setString(2, delivery.getScheduledAt());
            statement.setString(3, delivery.getPickedUpAt());
            statement.setString(4, delivery.getHandedOffAt());
            statement.setString(5, delivery.getLastUpdatedAt());
            statement.setString(6, delivery.getFailureReason());
            statement.setInt(7, delivery.getDeliveryId());
            if (statement.executeUpdate() == 0) {
                throw new IllegalArgumentException("Delivery not found: " + delivery.getDeliveryId());
            }
        }
    }

    private static Delivery map(ResultSet rs) throws SQLException {
        return new Delivery(
                rs.getInt("delivery_id"),
                rs.getInt("allocation_id"),
                rs.getString("current_state"),
                rs.getString("scheduled_at"),
                rs.getString("picked_up_at"),
                rs.getString("handed_off_at"),
                rs.getString("last_updated_at"),
                rs.getString("failure_reason")
        );
    }
}
