package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.AvailabilitySlot;
import com.example.carelink.model.AvailabilityStatus;
import com.example.carelink.model.Volunteer;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class AvailabilityDAO {

    public void addAvailability(AvailabilitySlot slot) throws SQLException {
        String sql = """
                INSERT INTO availability_slots (volunteer_id, start_time, end_time, availability_status)
                VALUES (?, ?, ?, ?)
                """;
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, slot.getVolunteerId());
            statement.setString(2, slot.getStartTime());
            statement.setString(3, slot.getEndTime());
            statement.setString(4, slot.getStatus().name());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    slot.setAvailabilityId(keys.getInt(1));
                }
            }
        }
    }

    public List<AvailabilitySlot> getAvailabilityByVolunteer(int volunteerId) throws SQLException {
        List<AvailabilitySlot> slots = new ArrayList<>();
        String sql = "SELECT * FROM availability_slots WHERE volunteer_id = ? ORDER BY start_time";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, volunteerId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    slots.add(map(result));
                }
            }
        }
        return slots;
    }

    public Optional<AvailabilitySlot> getById(int availabilityId) throws SQLException {
        String sql = "SELECT * FROM availability_slots WHERE availability_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, availabilityId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(map(result));
                }
            }
        }
        return Optional.empty();
    }

    /** True if the volunteer already has a slot that overlaps [start, end). Times are yyyy-MM-dd HH:mm. */
    public boolean hasOverlap(int volunteerId, String start, String end) throws SQLException {
        String sql = """
                SELECT 1 FROM availability_slots
                WHERE volunteer_id = ? AND start_time < ? AND end_time > ?
                LIMIT 1
                """;
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, volunteerId);
            statement.setString(2, end);
            statement.setString(3, start);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    public void updateStatus(int availabilityId, AvailabilityStatus status) throws SQLException {
        String sql = "UPDATE availability_slots SET availability_status = ? WHERE availability_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status.name());
            statement.setInt(2, availabilityId);
            statement.executeUpdate();
        }
    }

    public void delete(int availabilityId) throws SQLException {
        String sql = "DELETE FROM availability_slots WHERE availability_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, availabilityId);
            statement.executeUpdate();
        }
    }

    /** Volunteers (active accounts) with an AVAILABLE slot that fully covers [start, end]. */
    public List<Volunteer> findAvailableVolunteers(String start, String end) throws SQLException {
        List<Volunteer> volunteers = new ArrayList<>();
        String sql = """
                SELECT DISTINCT v.volunteer_id, v.account_id, v.notes, a.full_name, a.email
                FROM volunteers v
                JOIN accounts a ON a.account_id = v.account_id
                JOIN availability_slots s ON s.volunteer_id = v.volunteer_id
                WHERE a.is_active = 1
                  AND s.availability_status = 'AVAILABLE'
                  AND s.start_time <= ? AND s.end_time >= ?
                ORDER BY v.volunteer_id
                """;
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, start);
            statement.setString(2, end);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    volunteers.add(VolunteerDAO.map(result));
                }
            }
        }
        return volunteers;
    }

    /** The AVAILABLE slot of this volunteer that fully covers [start, end], if any. */
    public Optional<AvailabilitySlot> findCoveringSlot(int volunteerId, String start, String end)
            throws SQLException {
        String sql = """
                SELECT * FROM availability_slots
                WHERE volunteer_id = ? AND availability_status = 'AVAILABLE'
                  AND start_time <= ? AND end_time >= ?
                ORDER BY start_time LIMIT 1
                """;
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, volunteerId);
            statement.setString(2, start);
            statement.setString(3, end);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(map(result));
                }
            }
        }
        return Optional.empty();
    }

    private AvailabilitySlot map(ResultSet result) throws SQLException {
        return new AvailabilitySlot(
                result.getInt("availability_id"),
                result.getInt("volunteer_id"),
                result.getString("start_time"),
                result.getString("end_time"),
                AvailabilityStatus.valueOf(result.getString("availability_status")));
    }
}
