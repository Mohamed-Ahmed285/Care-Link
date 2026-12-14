package com.example.carelink.dao;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.DeliveryOutcomeSummary;
import com.example.carelink.model.DispatchLogRow;
import com.example.carelink.model.InventoryReportRow;
import com.example.carelink.model.PendingNeedRow;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class ReportDAO {

    public List<InventoryReportRow> getInventoryReport(String todayIso, String soonIso) throws SQLException {
        String sql = """
                SELECT si.item_id,
                       si.item_name,
                       si.category,
                       si.unit,
                       COALESCE(SUM(CASE WHEN l.lot_status = 'AVAILABLE' AND (l.expiry_date IS NULL OR l.expiry_date >= ?)
                                         THEN l.quantity_on_hand ELSE 0 END), 0) AS total_on_hand,
                       COALESCE(SUM(CASE WHEN l.lot_status = 'AVAILABLE' AND (l.expiry_date IS NULL OR l.expiry_date >= ?)
                                         THEN COALESCE(r.reserved_qty, 0) ELSE 0 END), 0) AS total_reserved,
                       COALESCE(SUM(CASE WHEN l.lot_status = 'AVAILABLE' AND (l.expiry_date IS NULL OR l.expiry_date >= ?)
                                         THEN MAX(0, l.quantity_on_hand - COALESCE(r.reserved_qty, 0))
                                         ELSE 0 END), 0) AS usable_qty,
                       COALESCE(SUM(CASE WHEN l.lot_status IN ('EXPIRED', 'DAMAGED')
                                         OR (l.lot_status = 'AVAILABLE' AND l.expiry_date IS NOT NULL AND l.expiry_date < ?)
                                         THEN l.quantity_on_hand ELSE 0 END), 0) AS expired_damaged_qty,
                       COALESCE(SUM(CASE WHEN l.lot_status = 'AVAILABLE' AND l.expiry_date IS NOT NULL
                                         AND l.expiry_date >= ? AND l.expiry_date <= ?
                                         THEN 1 ELSE 0 END), 0) AS expiring_soon_lots
                FROM supply_items si
                LEFT JOIN stock_lots l ON l.item_id = si.item_id
                LEFT JOIN (
                    SELECT lot_id, SUM(quantity) AS reserved_qty
                    FROM stock_reservations
                    WHERE reservation_status = 'ACTIVE'
                    GROUP BY lot_id
                ) r ON r.lot_id = l.lot_id
                GROUP BY si.item_id, si.item_name, si.category, si.unit
                ORDER BY si.item_name COLLATE NOCASE
                """;
        List<InventoryReportRow> rows = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, todayIso);
            statement.setString(2, todayIso);
            statement.setString(3, todayIso);
            statement.setString(4, todayIso);
            statement.setString(5, todayIso);
            statement.setString(6, soonIso);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    rows.add(new InventoryReportRow(
                            result.getInt("item_id"),
                            result.getString("item_name"),
                            result.getString("category"),
                            result.getString("unit"),
                            result.getInt("total_on_hand"),
                            result.getInt("total_reserved"),
                            result.getInt("usable_qty"),
                            result.getInt("expired_damaged_qty"),
                            result.getInt("expiring_soon_lots")
                    ));
                }
            }
        }
        return rows;
    }

    public List<PendingNeedRow> getPendingNeedsReport() throws SQLException {
        String sql = """
                SELECT ar.request_id,
                       ar.requester_name,
                       COALESCE(p.partner_name, 'Direct / Individual') AS partner_name,
                       ar.request_type,
                       ar.urgency,
                       ar.request_status,
                       COALESCE(si.item_name, COALESCE(ar.details, '-')) AS item_name,
                       COALESCE(ri.requested_quantity, 0) AS requested_quantity,
                       COALESCE(sa.open_shortage, 0) AS open_shortage,
                       ar.created_at
                FROM assistance_requests ar
                LEFT JOIN partners p ON p.partner_id = ar.partner_id
                LEFT JOIN request_items ri ON ri.request_id = ar.request_id
                LEFT JOIN supply_items si ON si.item_id = ri.item_id
                LEFT JOIN (
                    SELECT request_item_id, SUM(shortage_quantity) AS open_shortage
                    FROM shortage_alerts
                    WHERE alert_status = 'OPEN'
                    GROUP BY request_item_id
                ) sa ON sa.request_item_id = ri.request_item_id
                WHERE ar.request_status IN ('PENDING', 'UNDER_REVIEW', 'APPROVED', 'PARTIALLY_FULFILLED')
                ORDER BY ar.urgency DESC, ar.created_at ASC, ar.request_id ASC
                """;
        List<PendingNeedRow> rows = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                rows.add(new PendingNeedRow(
                        result.getInt("request_id"),
                        result.getString("requester_name"),
                        result.getString("partner_name"),
                        result.getString("request_type"),
                        result.getInt("urgency"),
                        result.getString("request_status"),
                        result.getString("item_name"),
                        result.getInt("requested_quantity"),
                        result.getInt("open_shortage"),
                        result.getString("created_at")
                ));
            }
        }
        return rows;
    }

    public DeliveryOutcomeSummary getDeliveryOutcomesSummary() throws SQLException {
        String countSql = "SELECT current_state, COUNT(*) AS cnt FROM deliveries GROUP BY current_state";
        int scheduled = 0;
        int pickedUp = 0;
        int failed = 0;
        int handedOff = 0;

        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement countStmt = connection.prepareStatement(countSql);
             ResultSet result = countStmt.executeQuery()) {
            while (result.next()) {
                String state = result.getString("current_state");
                int count = result.getInt("cnt");
                switch (state) {
                    case "SCHEDULED" -> scheduled = count;
                    case "PICKED_UP" -> pickedUp = count;
                    case "FAILED" -> failed = count;
                    case "HANDED_OFF" -> handedOff = count;
                    default -> {
                    }
                }
            }
        }

        String historySql = """
                SELECT dh.dispatch_action_id,
                       dh.delivery_id,
                       dh.command_name,
                       COALESCE(a.full_name, 'System') AS executed_by_name,
                       dh.result,
                       COALESCE(dh.details, '') AS details,
                       dh.executed_at
                FROM dispatch_history dh
                LEFT JOIN accounts a ON a.account_id = dh.executed_by
                ORDER BY dh.dispatch_action_id DESC
                LIMIT 50
                """;
        List<DispatchLogRow> actions = new ArrayList<>();
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement historyStmt = connection.prepareStatement(historySql);
             ResultSet result = historyStmt.executeQuery()) {
            while (result.next()) {
                actions.add(new DispatchLogRow(
                        result.getInt("dispatch_action_id"),
                        result.getInt("delivery_id"),
                        result.getString("command_name"),
                        result.getString("executed_by_name"),
                        result.getString("result"),
                        result.getString("details"),
                        result.getString("executed_at")
                ));
            }
        }

        int total = scheduled + pickedUp + failed + handedOff;
        return new DeliveryOutcomeSummary(total, scheduled, pickedUp, failed, handedOff, actions);
    }
}
