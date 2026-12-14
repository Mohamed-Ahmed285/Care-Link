package com.example.carelink;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Account;
import com.example.carelink.model.DeliveryOutcomeSummary;
import com.example.carelink.model.InventoryReportRow;
import com.example.carelink.model.PendingNeedRow;
import com.example.carelink.service.ReportService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportServiceTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearProperty() {
        System.clearProperty("carelink.db.url");
    }

    @Test
    void reportsReflectCommittedInventoryNeedsAndDeliveries() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account coordinator = TestDatabase.loginSeeded(ctx.accountService(), "coordinator@carelink.com", "coord123");
        Account warehouse = TestDatabase.loginSeeded(ctx.accountService(), "warehouse@carelink.com", "warehouse123");
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");

        seedWorkflowData(coordinator.getAccountId());

        ReportService reportService = ctx.reportService();

        // 1. Inventory report (accessible by warehouse staff and coordinator)
        List<InventoryReportRow> inventory = reportService.getInventoryReport(warehouse);
        InventoryReportRow riceRow = inventory.stream()
                .filter(r -> "Rice".equals(r.itemName())).findFirst().orElseThrow();
        assertEquals(70, riceRow.totalOnHand());
        assertEquals(12, riceRow.totalReserved());
        assertEquals(58, riceRow.usableQuantity());

        InventoryReportRow milkRow = inventory.stream()
                .filter(r -> "Milk".equals(r.itemName())).findFirst().orElseThrow();
        assertEquals(1, milkRow.expiringSoonLots()); // seeded +7 days lot falls within 14-day threshold

        // 2. Pending needs report
        List<PendingNeedRow> needs = reportService.getPendingNeedsReport(coordinator);
        assertEquals(1, needs.size());
        assertEquals("Amina Hassan", needs.get(0).requesterName());
        assertEquals("Rice", needs.get(0).itemName());
        assertEquals(20, needs.get(0).requestedQuantity());
        assertEquals(5, needs.get(0).openShortageQuantity());

        // 3. Delivery outcomes report
        DeliveryOutcomeSummary outcomes = reportService.getDeliveryOutcomesReport(coordinator);
        assertEquals(2, outcomes.totalDeliveries());
        assertEquals(1, outcomes.handedOffCount());
        assertEquals(1, outcomes.failedCount());
        assertEquals(1, outcomes.recentDispatchActions().size());
        assertEquals("CONFIRM_HANDOFF", outcomes.recentDispatchActions().get(0).commandName());

        // 4. Role enforcement
        assertThrows(SecurityException.class, () -> reportService.getInventoryReport(donor));
        assertThrows(SecurityException.class, () -> reportService.getPendingNeedsReport(warehouse));
        assertThrows(SecurityException.class, () -> reportService.getDeliveryOutcomesReport(warehouse));
        assertTrue(reportService.getInventoryReport(coordinator).size() >= 7);
    }

    private static void seedWorkflowData(int coordinatorId) throws Exception {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            conn.setAutoCommit(false);
            try {
                int riceItemId;
                int riceLotId;
                try (PreparedStatement q = conn.prepareStatement(
                        "SELECT l.lot_id, i.item_id FROM stock_lots l JOIN supply_items i ON i.item_id = l.item_id WHERE i.item_name = 'Rice' ORDER BY l.lot_id LIMIT 1");
                     ResultSet rs = q.executeQuery()) {
                    rs.next();
                    riceLotId = rs.getInt("lot_id");
                    riceItemId = rs.getInt("item_id");
                }

                int reqId;
                try (PreparedStatement req = conn.prepareStatement(
                        "INSERT INTO assistance_requests (requester_name, request_type, urgency, request_status) VALUES ('Amina Hassan', 'FOOD', 5, 'APPROVED')",
                        Statement.RETURN_GENERATED_KEYS)) {
                    req.executeUpdate();
                    try (ResultSet keys = req.getGeneratedKeys()) {
                        keys.next();
                        reqId = keys.getInt(1);
                    }
                }

                int reqItemId;
                try (PreparedStatement ri = conn.prepareStatement(
                        "INSERT INTO request_items (request_id, item_id, requested_quantity) VALUES (?, ?, 20)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ri.setInt(1, reqId);
                    ri.setInt(2, riceItemId);
                    ri.executeUpdate();
                    try (ResultSet keys = ri.getGeneratedKeys()) {
                        keys.next();
                        reqItemId = keys.getInt(1);
                    }
                }

                try (PreparedStatement alert = conn.prepareStatement(
                        "INSERT INTO shortage_alerts (request_item_id, available_quantity, requested_quantity, shortage_quantity, alert_status) VALUES (?, 15, 20, 5, 'OPEN')")) {
                    alert.setInt(1, reqItemId);
                    alert.executeUpdate();
                }

                int alloc1 = insertAllocation(conn, reqId);
                int alloc2 = insertAllocation(conn, reqId);

                try (PreparedStatement res = conn.prepareStatement(
                        "INSERT INTO stock_reservations (allocation_id, lot_id, quantity, reservation_status) VALUES (?, ?, 12, 'ACTIVE')")) {
                    res.setInt(1, alloc1);
                    res.setInt(2, riceLotId);
                    res.executeUpdate();
                }

                int del1 = insertDelivery(conn, alloc1, "HANDED_OFF");
                insertDelivery(conn, alloc2, "FAILED");

                try (PreparedStatement hist = conn.prepareStatement(
                        "INSERT INTO dispatch_history (delivery_id, command_name, executed_by, result, details) VALUES (?, 'CONFIRM_HANDOFF', ?, 'SUCCESS', 'Delivered to partner')")) {
                    hist.setInt(1, del1);
                    hist.setInt(2, coordinatorId);
                    hist.executeUpdate();
                }

                conn.commit();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        }
    }

    private static int insertAllocation(Connection conn, int reqId) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO allocations (request_id, policy_name, allocation_status) VALUES (?, 'FIFO', 'RESERVED')",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, reqId);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getInt(1);
            }
        }
    }

    private static int insertDelivery(Connection conn, int allocId, String state) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO deliveries (allocation_id, current_state) VALUES (?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, allocId);
            ps.setString(2, state);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getInt(1);
            }
        }
    }
}
