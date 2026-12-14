package com.example.carelink;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.database.DatabaseInitializer;
import com.example.carelink.model.Account;
import com.example.carelink.model.AidKit;
import com.example.carelink.model.KitComponentEntry;
import com.example.carelink.model.StockLot;
import com.example.carelink.model.SupplyItem;
import com.example.carelink.service.AidKitService;
import com.example.carelink.service.InventoryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CompositeAidKitTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearProperty() {
        System.clearProperty("carelink.db.url");
    }

    @Test
    void databaseInitializationIsIdempotentForSeededInventoryAndKits() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        DatabaseInitializer.initialize();

        Account warehouse = TestDatabase.loginSeeded(ctx.accountService(), "warehouse@carelink.com", "warehouse123");
        assertEquals(7, ctx.inventoryService().getAllItems(warehouse).size());
        assertEquals(3, ctx.aidKitService().getAllKits(warehouse).size());
    }

    @Test
    void leafAndCompositeExpandCorrectlyWithMultipliers() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account warehouse = TestDatabase.loginSeeded(ctx.accountService(), "warehouse@carelink.com", "warehouse123");

        SupplyItem rice = ctx.inventoryService().getAllItems(warehouse).stream()
                .filter(i -> "Rice".equals(i.getItemName())).findFirst().orElseThrow();
        assertEquals(Map.of(rice, 3), rice.expand(3));
        assertEquals(3, rice.getTotalUnitCount(3));

        AidKit familyKit = findKit(ctx.aidKitService().getAllKits(warehouse), "Family Relief Kit");
        Map<String, Integer> expanded = byName(ctx.aidKitService().expandKit(familyKit.getKitId(), 2));

        assertEquals(4, expanded.get("Soap"));
        assertEquals(2, expanded.get("Toothpaste"));
        assertEquals(2, expanded.get("Hand Sanitizer"));
        assertEquals(10, expanded.get("Rice"));
        assertEquals(4, expanded.get("Milk"));
    }

    @Test
    void editingSharedSubKitUpdatesAllParentKitPreviewsWhileExistingReservationKeepsOriginalQuantity() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account warehouse = TestDatabase.loginSeeded(ctx.accountService(), "warehouse@carelink.com", "warehouse123");
        AidKitService kitService = ctx.aidKitService();
        InventoryService inventoryService = ctx.inventoryService();

        List<AidKit> kits = kitService.getAllKits(warehouse);
        AidKit hygieneSubKit = findKit(kits, "Hygiene Sub-Kit");
        AidKit familyKit = findKit(kits, "Family Relief Kit");
        AidKit shelterKit = findKit(kits, "Shelter Kit");

        assertEquals(2, byName(kitService.expandKit(familyKit.getKitId(), 1)).get("Soap"));
        assertEquals(2, byName(kitService.expandKit(shelterKit.getKitId(), 1)).get("Soap"));

        // Reserve 4 bars of Soap from an existing allocation (simulating an earlier kit reservation).
        SupplyItem soap = inventoryService.getAllItems(warehouse).stream()
                .filter(i -> "Soap".equals(i.getItemName())).findFirst().orElseThrow();
        StockLot soapLot = inventoryService.getUsableLotsByItem(soap.getItemId()).get(0);
        int reservationId = insertActiveReservation(soapLot.getLotId(), 4);

        // Edit Hygiene Sub-Kit: change Soap from 2 -> 4.
        KitComponentEntry soapEntry = hygieneSubKit.getEntries().stream()
                .filter(e -> !e.component().isKit() && "Soap".equals(e.component().getName()))
                .findFirst().orElseThrow();
        kitService.updateComponentQuantity(warehouse, soapEntry.componentId(), 4);

        // Both parent kits automatically reflect the updated sub-kit totals.
        assertEquals(4, byName(kitService.expandKit(familyKit.getKitId(), 1)).get("Soap"));
        assertEquals(4, byName(kitService.expandKit(shelterKit.getKitId(), 1)).get("Soap"));

        // Existing reservation keeps its original quantity (4), leaving 36 usable out of 40.
        assertEquals(4, readReservationQuantity(reservationId));
        assertEquals(36, inventoryService.getTotalUsableQuantity(soap.getItemId()));
    }

    @Test
    void directAndIndirectCyclesAreRejected() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account coordinator = TestDatabase.loginSeeded(ctx.accountService(), "coordinator@carelink.com", "coord123");
        AidKitService kitService = ctx.aidKitService();

        List<AidKit> kits = kitService.getAllKits(coordinator);
        AidKit hygieneSubKit = findKit(kits, "Hygiene Sub-Kit");
        AidKit familyKit = findKit(kits, "Family Relief Kit");

        // Self-reference: Hygiene Sub-Kit -> Hygiene Sub-Kit
        assertThrows(IllegalArgumentException.class,
                () -> kitService.addSubKitToKit(coordinator, hygieneSubKit.getKitId(), hygieneSubKit.getKitId(), 1));

        // Indirect cycle: Family Relief Kit already contains Hygiene Sub-Kit, so Hygiene Sub-Kit cannot contain Family Relief Kit.
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> kitService.addSubKitToKit(coordinator, hygieneSubKit.getKitId(), familyKit.getKitId(), 1));
        assertTrue(ex.getMessage().toLowerCase().contains("circular"));
    }

    @Test
    void deleteKitBlocksInUseSubKitAndDeletesUnusedKit() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account warehouse = TestDatabase.loginSeeded(ctx.accountService(), "warehouse@carelink.com", "warehouse123");
        AidKitService kitService = ctx.aidKitService();

        AidKit hygieneSubKit = findKit(kitService.getAllKits(warehouse), "Hygiene Sub-Kit");
        IllegalArgumentException blocked = assertThrows(IllegalArgumentException.class,
                () -> kitService.deleteKit(warehouse, hygieneSubKit.getKitId()));
        assertTrue(blocked.getMessage().contains("Family Relief Kit"));

        AidKit tempKit = kitService.createKit(warehouse, "Temporary Pack", "For deletion test");
        SupplyItem soap = ctx.inventoryService().getAllItems(warehouse).stream()
                .filter(i -> "Soap".equals(i.getItemName())).findFirst().orElseThrow();
        kitService.addItemToKit(warehouse, tempKit.getKitId(), soap.getItemId(), 2);

        kitService.deleteKit(warehouse, tempKit.getKitId());
        assertTrue(kitService.getAllKits(warehouse).stream()
                .noneMatch(k -> k.getKitId() == tempKit.getKitId()));
    }

    @Test
    void expandKitToItemIdsAndInactiveComponentGuardsWork() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account warehouse = TestDatabase.loginSeeded(ctx.accountService(), "warehouse@carelink.com", "warehouse123");
        AidKitService kitService = ctx.aidKitService();
        InventoryService inventoryService = ctx.inventoryService();

        // In-memory Composite tree via AidKit.addComponent
        SupplyItem itemA = new SupplyItem(101, "Water", "FOOD", "LITER", null, true);
        SupplyItem itemB = new SupplyItem(102, "Biscuits", "FOOD", "PACK", null, true);
        AidKit inner = new AidKit("Inner", null);
        inner.addComponent(itemA, 2);
        AidKit outer = new AidKit("Outer", null);
        outer.addComponent(inner, 3);
        outer.addComponent(itemA, 1);
        outer.addComponent(itemB, 2);
        assertEquals(7, outer.expand(1).get(itemA));
        assertEquals(2, outer.expand(1).get(itemB));
        assertEquals(9, outer.getTotalUnitCount(1));

        // T3/T4 handoff contract: expandKitToItemIds
        AidKit shelterKit = findKit(kitService.getAllKits(warehouse), "Shelter Kit");
        SupplyItem blankets = inventoryService.getAllItems(warehouse).stream()
                .filter(i -> "Blankets".equals(i.getItemName())).findFirst().orElseThrow();
        Map<Integer, Integer> expandedIds = kitService.expandKitToItemIds(shelterKit.getKitId(), 3);
        assertEquals(6, expandedIds.get(blankets.getItemId()));

        // Inactive items and inactive sub-kits cannot be added to a kit
        SupplyItem inactiveItem = inventoryService.createItem(warehouse,
                new SupplyItem("Retired Item", "OTHER", "UNIT", null));
        inactiveItem.setActive(false);
        inventoryService.updateItem(warehouse, inactiveItem);
        assertThrows(IllegalArgumentException.class,
                () -> kitService.addItemToKit(warehouse, shelterKit.getKitId(), inactiveItem.getItemId(), 1));

        AidKit inactiveKit = kitService.createKit(warehouse, "Retired Kit", null);
        kitService.updateKit(warehouse, inactiveKit.getKitId(), "Retired Kit", null, false);
        assertThrows(IllegalArgumentException.class,
                () -> kitService.addSubKitToKit(warehouse, shelterKit.getKitId(), inactiveKit.getKitId(), 1));
    }

    private static AidKit findKit(List<AidKit> kits, String name) {
        return kits.stream().filter(k -> name.equals(k.getKitName())).findFirst().orElseThrow();
    }

    private static Map<String, Integer> byName(Map<SupplyItem, Integer> expanded) {
        return expanded.entrySet().stream()
                .collect(java.util.stream.Collectors.toMap(e -> e.getKey().getItemName(), Map.Entry::getValue));
    }

    private static int insertActiveReservation(int lotId, int quantity) throws Exception {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            conn.setAutoCommit(false);
            try {
                int requestId;
                try (PreparedStatement req = conn.prepareStatement(
                        "INSERT INTO assistance_requests (requester_name, request_type, urgency, request_status) VALUES ('Test', 'HYGIENE', 3, 'APPROVED')",
                        Statement.RETURN_GENERATED_KEYS)) {
                    req.executeUpdate();
                    try (ResultSet keys = req.getGeneratedKeys()) {
                        keys.next();
                        requestId = keys.getInt(1);
                    }
                }
                int allocationId;
                try (PreparedStatement alloc = conn.prepareStatement(
                        "INSERT INTO allocations (request_id, policy_name, allocation_status) VALUES (?, 'FIFO', 'RESERVED')",
                        Statement.RETURN_GENERATED_KEYS)) {
                    alloc.setInt(1, requestId);
                    alloc.executeUpdate();
                    try (ResultSet keys = alloc.getGeneratedKeys()) {
                        keys.next();
                        allocationId = keys.getInt(1);
                    }
                }
                int reservationId;
                try (PreparedStatement res = conn.prepareStatement(
                        "INSERT INTO stock_reservations (allocation_id, lot_id, quantity, reservation_status) VALUES (?, ?, ?, 'ACTIVE')",
                        Statement.RETURN_GENERATED_KEYS)) {
                    res.setInt(1, allocationId);
                    res.setInt(2, lotId);
                    res.setInt(3, quantity);
                    res.executeUpdate();
                    try (ResultSet keys = res.getGeneratedKeys()) {
                        keys.next();
                        reservationId = keys.getInt(1);
                    }
                }
                conn.commit();
                return reservationId;
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        }
    }

    private static int readReservationQuantity(int reservationId) throws Exception {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement stmt = conn.prepareStatement("SELECT quantity FROM stock_reservations WHERE reservation_id = ?")) {
            stmt.setInt(1, reservationId);
            try (ResultSet rs = stmt.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }
}
