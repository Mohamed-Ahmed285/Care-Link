
package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.PartnerOrganization;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class PartnerDAO {

    public void addPartner(PartnerOrganization partner) throws SQLException {
        try (Connection connection =
                     DatabaseConnection.getInstance().getConnection()) {
            addPartner(connection, partner);
        }
    }

    // Uses an existing connection so partner creation can share a transaction.
    public void addPartner(Connection connection, PartnerOrganization partner)
            throws SQLException {

        String sql = """
                INSERT INTO partners (
                    partner_name, partner_type, address, contact_name,
                    contact_email, contact_phone, has_cold_storage,
                    shelter_program_approved
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement =
                     connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            statement.setString(1, partner.getPartnerName());
            statement.setString(2, partner.getPartnerType());
            statement.setString(3, partner.getAddress());
            statement.setString(4, partner.getContactName());
            statement.setString(5, partner.getContactEmail());
            statement.setString(6, partner.getContactPhone());
            statement.setInt(7, partner.hasColdStorage() ? 1 : 0);
            statement.setInt(8, partner.isShelterProgramApproved() ? 1 : 0);

            statement.executeUpdate();

            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    partner.setPartnerId(keys.getInt(1));
                } else {
                    throw new SQLException("Failed to retrieve the new partner ID.");
                }
            }
        }
    }

    public void updatePartner(PartnerOrganization partner) throws SQLException {
        String sql = """
                UPDATE partners
                SET partner_name = ?, partner_type = ?, address = ?, contact_name = ?,
                    contact_email = ?, contact_phone = ?, is_active = ?,
                    has_cold_storage = ?, shelter_program_approved = ?
                WHERE partner_id = ?
                """;

        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setString(1, partner.getPartnerName());
            statement.setString(2, partner.getPartnerType());
            statement.setString(3, partner.getAddress());
            statement.setString(4, partner.getContactName());
            statement.setString(5, partner.getContactEmail());
            statement.setString(6, partner.getContactPhone());
            statement.setInt(7, partner.isActive() ? 1 : 0);
            statement.setInt(8, partner.hasColdStorage() ? 1 : 0);
            statement.setInt(9, partner.isShelterProgramApproved() ? 1 : 0);
            statement.setInt(10, partner.getPartnerId());

            statement.executeUpdate();
        }
    }

    public Optional<PartnerOrganization> getPartnerById(int id) throws SQLException {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            return getPartnerById(connection, id);
        }
    }

    public Optional<PartnerOrganization> getPartnerById(Connection connection, int id) throws SQLException {
        String sql = "SELECT * FROM partners WHERE partner_id = ?";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setInt(1, id);

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return Optional.of(mapPartner(result));
                }
            }
        }

        return Optional.empty();
    }

    public List<PartnerOrganization> getAllPartners() throws SQLException {
        List<PartnerOrganization> partners = new ArrayList<>();
        String sql = "SELECT * FROM partners ORDER BY partner_id";

        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {

            while (result.next()) {
                partners.add(mapPartner(result));
            }
        }

        return partners;
    }

    public PartnerOrganization getPartnerByName(String partnerName) throws SQLException {
        try (Connection connection =
                     DatabaseConnection.getInstance().getConnection()) {
            return getPartnerByName(connection, partnerName);
        }
    }

    // Uses the transaction connection instead of opening another connection.
    public PartnerOrganization getPartnerByName(
            Connection connection, String partnerName) throws SQLException {

        String sql = """
                SELECT *
                FROM partners
                WHERE partner_name = ? COLLATE NOCASE
                LIMIT 1
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, partnerName);

            try (ResultSet result = statement.executeQuery()) {
                if (result.next()) {
                    return mapPartner(result);
                }
            }
        }

        return null;
    }

    private PartnerOrganization mapPartner(ResultSet result) throws SQLException {
        PartnerOrganization partner = new PartnerOrganization(
                result.getInt("partner_id"),
                result.getString("partner_name"),
                result.getString("partner_type"),
                result.getString("address"),
                result.getString("contact_name"),
                result.getString("contact_email"),
                result.getString("contact_phone"),
                result.getInt("is_active") == 1,
                result.getString("created_at")
        );

        partner.setHasColdStorage(result.getInt("has_cold_storage") == 1);
        partner.setShelterProgramApproved(
                result.getInt("shelter_program_approved") == 1
        );

        return partner;
    }
}
