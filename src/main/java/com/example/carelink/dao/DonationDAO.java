package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.DonationDelivery;
import com.example.carelink.model.DonationStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class DonationDAO {

    private static final String BASE_SELECT = """
            SELECT d.donation_id, d.donor_account_id, d.partner_id, d.received_by,
                   d.received_at, d.notes, d.donation_status,
                   donor.full_name AS donor_name,
                   p.partner_name AS partner_name,
                   staff.full_name AS received_by_name,
                   COALESCE(lot_agg.lot_count, 0) AS lot_count,
                   COALESCE(lot_agg.total_qty, 0) AS total_qty
            FROM donation_deliveries d
            LEFT JOIN accounts donor ON donor.account_id = d.donor_account_id
            LEFT JOIN partners p ON p.partner_id = d.partner_id
            LEFT JOIN accounts staff ON staff.account_id = d.received_by
            LEFT JOIN (
                SELECT donation_id, COUNT(*) AS lot_count, SUM(quantity_received) AS total_qty
                FROM stock_lots
                GROUP BY donation_id
            ) lot_agg ON lot_agg.donation_id = d.donation_id
            """;

    public void addDonation(DonationDelivery donation) throws SQLException {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            addDonation(connection, donation);
        }
    }

    public void addDonation(Connection connection, DonationDelivery donation) throws SQLException {
        String sql = """
                INSERT INTO donation_deliveries
                (donor_account_id, partner_id, received_by, notes, donation_status)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            setNullableInt(statement, 1, donation.getDonorAccountId());
            setNullableInt(statement, 2, donation.getPartnerId());
            setNullableInt(statement, 3, donation.getReceivedBy());
            statement.setString(4, donation.getNotes());
            statement.setString(5, donation.getStatus().name());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    donation.setDonationId(keys.getInt(1));
                }
            }
        }
    }

    public Optional<DonationDelivery> getById(int donationId) throws SQLException {
        String sql = BASE_SELECT + " WHERE d.donation_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, donationId);
            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(map(result));
                }
            }
        }
        return Optional.empty();
    }

    public List<DonationDelivery> getByDonorAccount(int accountId) throws SQLException {
        String sql = BASE_SELECT + " WHERE d.donor_account_id = ? ORDER BY d.donation_id DESC";
        List<DonationDelivery> list = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, accountId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    list.add(map(result));
                }
            }
        }
        return list;
    }

    public List<DonationDelivery> getByStatus(DonationStatus status) throws SQLException {
        String sql = BASE_SELECT + " WHERE d.donation_status = ? ORDER BY d.donation_id DESC";
        List<DonationDelivery> list = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status.name());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    list.add(map(result));
                }
            }
        }
        return list;
    }

    public void updateStatus(int donationId, DonationStatus status, Integer receivedBy) throws SQLException {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            updateStatus(connection, donationId, status, receivedBy);
        }
    }

    public int updateStatus(Connection connection, int donationId, DonationStatus status, Integer receivedBy)
            throws SQLException {
        String sql = """
                UPDATE donation_deliveries
                SET donation_status = ?,
                    received_by = COALESCE(?, received_by),
                    received_at = CASE WHEN ? = 'RECEIVED' THEN CURRENT_TIMESTAMP ELSE received_at END
                WHERE donation_id = ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status.name());
            setNullableInt(statement, 2, receivedBy);
            statement.setString(3, status.name());
            statement.setInt(4, donationId);
            return statement.executeUpdate();
        }
    }

    public boolean markReceivedIfExpected(Connection connection, int donationId, int receivedBy) throws SQLException {
        String sql = """
                UPDATE donation_deliveries
                SET donation_status = 'RECEIVED',
                    received_by = ?,
                    received_at = CURRENT_TIMESTAMP
                WHERE donation_id = ? AND donation_status = 'EXPECTED'
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, receivedBy);
            statement.setInt(2, donationId);
            return statement.executeUpdate() == 1;
        }
    }

    private DonationDelivery map(ResultSet result) throws SQLException {
        int donorId = result.getInt("donor_account_id");
        Integer donorAccountId = result.wasNull() ? null : donorId;
        int pId = result.getInt("partner_id");
        Integer partnerId = result.wasNull() ? null : pId;
        int rId = result.getInt("received_by");
        Integer receivedBy = result.wasNull() ? null : rId;

        DonationDelivery delivery = new DonationDelivery(
                result.getInt("donation_id"),
                donorAccountId,
                partnerId,
                receivedBy,
                result.getString("received_at"),
                result.getString("notes"),
                DonationStatus.valueOf(result.getString("donation_status"))
        );
        delivery.setDisplayDetails(
                result.getString("donor_name"),
                result.getString("partner_name"),
                result.getString("received_by_name"),
                result.getInt("lot_count"),
                result.getInt("total_qty")
        );
        return delivery;
    }

    private static void setNullableInt(PreparedStatement statement, int index, Integer value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.INTEGER);
        } else {
            statement.setInt(index, value);
        }
    }
}
