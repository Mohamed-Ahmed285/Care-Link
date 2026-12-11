package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Volunteer;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class VolunteerDAO {

    private static final String SELECT_WITH_ACCOUNT = """
            SELECT v.volunteer_id, v.account_id, v.notes, a.full_name, a.email
            FROM volunteers v
            JOIN accounts a ON a.account_id = v.account_id
            """;

    public void addVolunteer(Volunteer volunteer) throws SQLException {
        String sql = "INSERT INTO volunteers (account_id, notes) VALUES (?, ?)";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, volunteer.getAccountId());
            statement.setString(2, volunteer.getNotes());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    volunteer.setVolunteerId(keys.getInt(1));
                }
            }
        }
    }

    public Optional<Volunteer> getVolunteerByAccountId(int accountId) throws SQLException {
        String sql = SELECT_WITH_ACCOUNT + " WHERE v.account_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, accountId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(map(result));
                }
            }
        }
        return Optional.empty();
    }

    public List<Volunteer> getAllVolunteers() throws SQLException {
        List<Volunteer> volunteers = new ArrayList<>();
        String sql = SELECT_WITH_ACCOUNT + " ORDER BY v.volunteer_id";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                volunteers.add(map(result));
            }
        }
        return volunteers;
    }

    static Volunteer map(ResultSet result) throws SQLException {
        Volunteer volunteer = new Volunteer(
                result.getInt("volunteer_id"), result.getInt("account_id"), result.getString("notes"));
        volunteer.setAccountDetails(result.getString("full_name"), result.getString("email"));
        return volunteer;
    }
}
