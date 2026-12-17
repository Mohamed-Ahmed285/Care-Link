package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.LotStatus;
import com.example.carelink.model.StockLot;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class StockLotDAO {

    private static final String BASE_SELECT = """
            SELECT l.lot_id, l.item_id, l.donation_id, l.quantity_received, l.quantity_on_hand,
                   l.expiry_date, l.received_at, l.lot_status,
                   si.item_name, si.category AS item_category, si.unit AS item_unit,
                   COALESCE(donor.full_name, p.partner_name) AS source_name,
                   COALESCE((
                       SELECT SUM(r.quantity)
                       FROM stock_reservations r
                       WHERE r.lot_id = l.lot_id AND r.reservation_status = 'ACTIVE'
                   ), 0) AS reserved_qty
            FROM stock_lots l
            JOIN supply_items si ON si.item_id = l.item_id
            LEFT JOIN donation_deliveries d ON d.donation_id = l.donation_id
            LEFT JOIN accounts donor ON donor.account_id = d.donor_account_id
            LEFT JOIN partners p ON p.partner_id = d.partner_id
            """;

    public void addLot(StockLot lot) throws SQLException {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            addLot(connection, lot);
        }
    }

    public void addLot(Connection connection, StockLot lot) throws SQLException {
        String sql = """
                INSERT INTO stock_lots
                (item_id, donation_id, quantity_received, quantity_on_hand, expiry_date, lot_status)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, lot.getItemId());
            if (lot.getDonationId() == null) {
                statement.setNull(2, Types.INTEGER);
            } else {
                statement.setInt(2, lot.getDonationId());
            }
            statement.setInt(3, lot.getQuantityReceived());
            statement.setInt(4, lot.getQuantityOnHand());
            if (lot.getExpiryDate() == null || lot.getExpiryDate().isBlank()) {
                statement.setNull(5, Types.VARCHAR);
            } else {
                statement.setString(5, lot.getExpiryDate());
            }
            statement.setString(6, lot.getStatus().name());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    lot.setLotId(keys.getInt(1));
                }
            }
        }
    }

    public Optional<StockLot> getById(int lotId) throws SQLException {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            return getById(connection, lotId);
        }
    }

    /** Reads a lot using a caller-owned connection, so the result can be checked within a transaction. */
    public Optional<StockLot> getById(Connection connection, int lotId) throws SQLException {
        String sql = BASE_SELECT + " WHERE l.lot_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, lotId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result)) : Optional.empty();
            }
        }
    }

    public List<StockLot> getAllLots() throws SQLException {
        String sql = BASE_SELECT + " ORDER BY l.lot_id DESC";
        List<StockLot> lots = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                lots.add(map(result));
            }
        }
        return lots;
    }

    public List<StockLot> getLotsByItem(int itemId) throws SQLException {
        String sql = BASE_SELECT + " WHERE l.item_id = ? ORDER BY (l.expiry_date IS NULL), l.expiry_date ASC, l.lot_id ASC";
        List<StockLot> lots = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, itemId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    lots.add(map(result));
                }
            }
        }
        return lots;
    }

    public List<StockLot> getLotsByDonation(int donationId) throws SQLException {
        String sql = BASE_SELECT + " WHERE l.donation_id = ? ORDER BY l.lot_id ASC";
        List<StockLot> lots = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, donationId);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    lots.add(map(result));
                }
            }
        }
        return lots;
    }

    /**
     * Returns AVAILABLE, non-expired lots for an item that still have positive usable quantity,
     * ordered by soonest expiry date first (FEFO).
     */
    public List<StockLot> getUsableLotsByItem(int itemId, String todayIso) throws SQLException {
        String sql = BASE_SELECT + """
                WHERE l.item_id = ?
                  AND l.lot_status = 'AVAILABLE'
                  AND (l.expiry_date IS NULL OR l.expiry_date >= ?)
                ORDER BY (l.expiry_date IS NULL), l.expiry_date ASC, l.received_at ASC, l.lot_id ASC
                """;
        List<StockLot> usable = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, itemId);
            statement.setString(2, todayIso);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    StockLot lot = map(result);
                    if (lot.getUsableQuantity() > 0) {
                        usable.add(lot);
                    }
                }
            }
        }
        return usable;
    }

    /**
     * Returns total usable quantity per supply item in a single SQL query (non-expired AVAILABLE lots minus ACTIVE reservations).
     */
    public Map<Integer, Integer> getUsableStockByItem(String todayIso) throws SQLException {
        String sql = """
                SELECT si.item_id,
                       COALESCE(SUM(CASE WHEN l.lot_status = 'AVAILABLE'
                                         AND (l.expiry_date IS NULL OR l.expiry_date >= ?)
                                         THEN MAX(0, l.quantity_on_hand - COALESCE(r.reserved_qty, 0))
                                         ELSE 0 END), 0) AS usable_qty
                FROM supply_items si
                LEFT JOIN stock_lots l ON l.item_id = si.item_id
                LEFT JOIN (
                    SELECT lot_id, SUM(quantity) AS reserved_qty
                    FROM stock_reservations
                    WHERE reservation_status = 'ACTIVE'
                    GROUP BY lot_id
                ) r ON r.lot_id = l.lot_id
                GROUP BY si.item_id
                ORDER BY si.item_id ASC
                """;
        Map<Integer, Integer> totals = new LinkedHashMap<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, todayIso);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    totals.put(result.getInt("item_id"), result.getInt("usable_qty"));
                }
            }
        }
        return totals;
    }

    public void updateStatus(int lotId, LotStatus status) throws SQLException {
        String sql = "UPDATE stock_lots SET lot_status = ? WHERE lot_id = ?";
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status.name());
            statement.setInt(2, lotId);
            statement.executeUpdate();
        }
    }

    public void consumeQuantity(Connection connection, int lotId, int quantity) throws SQLException {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Consumed quantity must be positive.");
        }
        StockLot lot = getById(connection, lotId)
                .orElseThrow(() -> new IllegalStateException("Stock lot #" + lotId + " no longer exists."));
        if (lot.getStatus() != LotStatus.AVAILABLE) {
            throw new IllegalStateException(
                    "Stock lot #" + lotId + " is " + lot.getStatus() + " and cannot be picked up.");
        }
        if (lot.getExpiryDate() != null && !lot.getExpiryDate().isBlank()
                && lot.getExpiryDate().compareTo(LocalDate.now().toString()) < 0) {
            throw new IllegalStateException(
                    "Stock lot #" + lotId + " expired on " + lot.getExpiryDate() + " and cannot be picked up.");
        }
        if (lot.getQuantityOnHand() < quantity) {
            throw new IllegalStateException(
                    "Insufficient on-hand stock in lot #" + lotId
                            + " (needed " + quantity + ", on hand " + lot.getQuantityOnHand() + ").");
        }
        int newOnHand = lot.getQuantityOnHand() - quantity;
        LotStatus newStatus = (newOnHand == 0) ? LotStatus.DEPLETED : lot.getStatus();
        String sql = """
                UPDATE stock_lots
                SET quantity_on_hand = ?,
                    lot_status = ?
                WHERE lot_id = ?
                  AND quantity_on_hand >= ?
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, newOnHand);
            statement.setString(2, newStatus.name());
            statement.setInt(3, lotId);
            statement.setInt(4, quantity);
            if (statement.executeUpdate() == 0) {
                throw new IllegalStateException("Stock lot #" + lotId + " changed during pickup.");
            }
        }
    }

    public int markExpiredLots(String todayIso) throws SQLException {
        String sql = """
                UPDATE stock_lots
                SET lot_status = 'EXPIRED'
                WHERE lot_status = 'AVAILABLE'
                  AND expiry_date IS NOT NULL
                  AND expiry_date < ?
                """;
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, todayIso);
            return statement.executeUpdate();
        }
    }

    private StockLot map(ResultSet result) throws SQLException {
        int dId = result.getInt("donation_id");
        Integer donationId = result.wasNull() ? null : dId;
        StockLot lot = new StockLot(
                result.getInt("lot_id"),
                result.getInt("item_id"),
                donationId,
                result.getInt("quantity_received"),
                result.getInt("quantity_on_hand"),
                result.getInt("reserved_qty"),
                result.getString("expiry_date"),
                result.getString("received_at"),
                LotStatus.valueOf(result.getString("lot_status"))
        );
        lot.setItemDetails(
                result.getString("item_name"),
                result.getString("item_category"),
                result.getString("item_unit")
        );
        lot.setSourceName(result.getString("source_name"));
        return lot;
    }
}
