package com.example.carelink;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Account;
import com.example.carelink.model.DonationDelivery;
import com.example.carelink.model.DonationItemLine;
import com.example.carelink.model.DonationStatus;
import com.example.carelink.model.LotStatus;
import com.example.carelink.model.PartnerOrganization;
import com.example.carelink.model.StockLot;
import com.example.carelink.model.SupplyItem;
import com.example.carelink.service.InventoryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventoryServiceTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearProperty() {
        System.clearProperty("carelink.db.url");
    }

    @Test
    void supplyItemCrudAndDuplicateValidation() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account warehouse = TestDatabase.loginSeeded(ctx.accountService(), "warehouse@carelink.com", "warehouse123");
        InventoryService service = ctx.inventoryService();

        SupplyItem created = service.createItem(warehouse,
                new SupplyItem("Baby Formula", "food", "can", "Infant formula"));
        assertTrue(created.getItemId() > 0);
        assertEquals("FOOD", created.getCategory());
        assertEquals("CAN", created.getUnit());

        assertThrows(IllegalArgumentException.class,
                () -> service.createItem(warehouse, new SupplyItem("baby formula", "FOOD", "CAN", null)));

        created.setUnit("TIN");
        service.updateItem(warehouse, created);
        assertEquals("TIN", service.getAllItems(warehouse).stream()
                .filter(i -> i.getItemId() == created.getItemId()).findFirst().orElseThrow().getUnit());
    }

    @Test
    void donorPledgeAndWarehouseReceiveWorkflow() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");
        Account warehouse = TestDatabase.loginSeeded(ctx.accountService(), "warehouse@carelink.com", "warehouse123");
        InventoryService service = ctx.inventoryService();

        SupplyItem rice = service.getActiveItems(donor).stream()
                .filter(i -> "Rice".equals(i.getItemName())).findFirst().orElseThrow();

        SupplyItem blankets = service.getActiveItems(donor).stream()
                .filter(i -> "Blankets".equals(i.getItemName())).findFirst().orElseThrow();

        SupplyItem chicken = service.getActiveItems(donor).stream()
                .filter(i -> "Chilled Chicken".equals(i.getItemName())).findFirst().orElseThrow();

        DonationDelivery pledge = service.createDonorPledge(
                donor, chicken.getItemId(), 15, "2027-08-01", "Chilled poultry");
        assertEquals(DonationStatus.EXPECTED, pledge.getStatus());

        // One-click receipt parses multi-word item name, quantity, and expiry date from the pledge.
        StockLot receivedLot = service.receiveExpectedDonation(warehouse, pledge.getDonationId());
        assertEquals(chicken.getItemId(), receivedLot.getItemId());
        assertEquals(15, receivedLot.getQuantityOnHand());
        assertEquals("2027-08-01", receivedLot.getExpiryDate());
        assertEquals(LotStatus.AVAILABLE, receivedLot.getStatus());

        // Non-perishable item (Blankets) works without expiry date or extra notes.
        DonationDelivery noExpiryPledge = service.createDonorPledge(donor, blankets.getItemId(), 7, null, null);
        StockLot noExpiryLot = service.receiveExpectedDonation(warehouse, noExpiryPledge.getDonationId());
        assertEquals(blankets.getItemId(), noExpiryLot.getItemId());
        assertEquals(7, noExpiryLot.getQuantityOnHand());
        assertEquals(null, noExpiryLot.getExpiryDate());

        // Perishable item (Rice) requires an expiry date on pledge and direct delivery.
        assertThrows(IllegalArgumentException.class,
                () -> service.createDonorPledge(donor, rice.getItemId(), 5, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> service.recordDonationWithLot(warehouse, donor.getAccountId(), null,
                        rice.getItemId(), 5, null, "Missing expiry"));

        // Creating a custom non-expiry item vs. expiry-required item enforces requiresExpiry cleanly.
        SupplyItem books = service.createItem(warehouse,
                new SupplyItem("Books", "OTHER", "COPY", "Reading books", false));
        StockLot booksLot = service.recordDonationWithLot(warehouse, donor.getAccountId(), null,
                books.getItemId(), 10, null, "No expiry needed");
        assertEquals(LotStatus.AVAILABLE, booksLot.getStatus());

        SupplyItem cannedBeans = service.createItem(warehouse,
                new SupplyItem("Canned Beans", "FOOD", "CAN", "Canned food", true));
        assertThrows(IllegalArgumentException.class,
                () -> service.recordDonationWithLot(warehouse, donor.getAccountId(), null,
                        cannedBeans.getItemId(), 10, null, "Missing expiry"));
        StockLot beansLot = service.recordDonationWithLot(warehouse, donor.getAccountId(), null,
                cannedBeans.getItemId(), 10, "2028-01-15", "With expiry");
        assertEquals("2028-01-15", beansLot.getExpiryDate());

        DonationDelivery updated = service.getDonationsForDonor(donor).stream()
                .filter(d -> d.getDonationId() == pledge.getDonationId()).findFirst().orElseThrow();
        assertEquals(DonationStatus.RECEIVED, updated.getStatus());

        // A second pledge can be cancelled before receipt, but not after receipt.
        DonationDelivery second = service.createDonorPledge(donor, blankets.getItemId(), 5, null, null);
        service.cancelDonorPledge(donor, second.getDonationId());
        assertThrows(IllegalArgumentException.class, () -> service.cancelDonorPledge(donor, pledge.getDonationId()));
    }

    @Test
    void usableLotsRespectActiveReservationsExpiryAndFefoOrder() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account warehouse = TestDatabase.loginSeeded(ctx.accountService(), "warehouse@carelink.com", "warehouse123");
        InventoryService service = ctx.inventoryService();

        SupplyItem milk = service.getAllItems(warehouse).stream()
                .filter(i -> "Milk".equals(i.getItemName())).findFirst().orElseThrow();

        // Past-date lot is created automatically as EXPIRED with 0 usable quantity.
        PartnerOrganization foodBank = service.getActivePartners(warehouse).get(0);
        StockLot pastLot = service.recordDonationWithLot(warehouse, null, foodBank.getPartnerId(),
                milk.getItemId(), 12, "2020-01-01", "Expired batch");
        assertEquals(LotStatus.EXPIRED, pastLot.getStatus());
        assertEquals(0, pastLot.getUsableQuantity());

        // An existing AVAILABLE lot whose expiry date is already in the past expires automatically when read.
        StockLot staleLot = service.recordDonationWithLot(warehouse, null, foodBank.getPartnerId(),
                milk.getItemId(), 5, LocalDate.now().plusDays(10).toString(), "Soon stale");
        forceExpiryDate(staleLot.getLotId(), "2020-01-01");

        StockLot damagedLot = service.recordDonationWithLot(warehouse, null, foodBank.getPartnerId(),
                milk.getItemId(), 8, LocalDate.now().plusDays(15).toString(), "Crushed box");
        service.updateLotStatus(warehouse, damagedLot.getLotId(), LotStatus.DAMAGED);

        // Usable lots exclude both past-expiry and damaged lots, and sort soonest expiry first.
        List<StockLot> usable = service.getUsableLotsByItem(milk.getItemId());
        assertEquals(2, usable.size());
        assertTrue(usable.get(0).getExpiryDate().compareTo(usable.get(1).getExpiryDate()) <= 0);
        assertEquals(10, usable.get(0).getUsableQuantity());
        assertEquals(25, usable.get(1).getUsableQuantity());

        // Active reservation subtracts from usable quantity; released reservation does not.
        addReservation(usable.get(0).getLotId(), 4, "ACTIVE");
        addReservation(usable.get(0).getLotId(), 3, "RELEASED");
        List<StockLot> afterReserve = service.getUsableLotsByItem(milk.getItemId());
        assertEquals(6, afterReserve.get(0).getUsableQuantity());
        assertEquals(31, service.getTotalUsableQuantity(milk.getItemId()));

        // The stale lot is now persisted as EXPIRED automatically without any manual trigger.
        StockLot autoExpired = service.getLotsByItem(warehouse, milk.getItemId()).stream()
                .filter(l -> l.getLotId() == staleLot.getLotId()).findFirst().orElseThrow();
        assertEquals(LotStatus.EXPIRED, autoExpired.getStatus());
    }

    @Test
    void roleAccessControlIsEnforcedInServiceLayer() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");
        Account volunteer = TestDatabase.loginSeeded(ctx.accountService(), "volunteer@carelink.com", "volunteer123");
        Account warehouse = TestDatabase.loginSeeded(ctx.accountService(), "warehouse@carelink.com", "warehouse123");
        InventoryService service = ctx.inventoryService();

        assertThrows(SecurityException.class,
                () -> service.createItem(donor, new SupplyItem("Water", "FOOD", "LITER", null)));
        assertThrows(SecurityException.class, () -> service.getAllLots(volunteer));
        assertThrows(SecurityException.class,
                () -> service.createDonorPledge(warehouse, 1, 5, null, null));

        // Warehouse staff can look up active donors and partners without hitting Coordinator-only restrictions.
        assertTrue(service.getDonorAccounts(warehouse).stream()
                .anyMatch(a -> "donor@carelink.com".equals(a.getEmail())));
        assertEquals(2, service.getActivePartners(warehouse).size());
    }

    @Test
    void validationGuardsProtectExpiryRolesAndReservedLots() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");
        Account volunteer = TestDatabase.loginSeeded(ctx.accountService(), "volunteer@carelink.com", "volunteer123");
        Account warehouse = TestDatabase.loginSeeded(ctx.accountService(), "warehouse@carelink.com", "warehouse123");
        InventoryService service = ctx.inventoryService();

        SupplyItem milk = service.getAllItems(warehouse).stream()
                .filter(i -> "Milk".equals(i.getItemName())).findFirst().orElseThrow();

        // Donor pledge rejects past expiry dates.
        assertThrows(IllegalArgumentException.class,
                () -> service.createDonorPledge(donor, milk.getItemId(), 5, "2020-01-01", "Expired"));

        // Recording a donation rejects a non-DONOR account as donorAccountId.
        assertThrows(IllegalArgumentException.class,
                () -> service.recordDonationWithLot(warehouse, volunteer.getAccountId(), null,
                        milk.getItemId(), 5, null, "Wrong role"));

        // Past-expiry lot is marked EXPIRED automatically and cannot be marked AVAILABLE or EXPIRED manually.
        StockLot expiredLot = service.recordDonationWithLot(warehouse, donor.getAccountId(), null,
                milk.getItemId(), 6, "2020-01-01", "Old batch");
        assertEquals(LotStatus.EXPIRED, expiredLot.getStatus());
        assertEquals(0, expiredLot.getUsableQuantity());
        assertThrows(IllegalArgumentException.class,
                () -> service.updateLotStatus(warehouse, expiredLot.getLotId(), LotStatus.AVAILABLE));
        assertThrows(IllegalArgumentException.class,
                () -> service.updateLotStatus(warehouse, expiredLot.getLotId(), LotStatus.EXPIRED));

        // Lot with an ACTIVE reservation cannot be marked DAMAGED/EXPIRED.
        StockLot activeLot = service.getUsableLotsByItem(milk.getItemId()).get(0);
        addReservation(activeLot.getLotId(), 2, "ACTIVE");
        assertThrows(IllegalArgumentException.class,
                () -> service.updateLotStatus(warehouse, activeLot.getLotId(), LotStatus.DAMAGED));

        // Single-query getUsableStockByItem matches per-item getTotalUsableQuantity.
        assertEquals(service.getTotalUsableQuantity(milk.getItemId()),
                service.getUsableStockByItem().get(milk.getItemId()));
    }

    @Test
    void deleteItemBlocksReferencedItemAndDeletesUnusedItem() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account warehouse = TestDatabase.loginSeeded(ctx.accountService(), "warehouse@carelink.com", "warehouse123");
        InventoryService service = ctx.inventoryService();

        SupplyItem soap = service.getAllItems(warehouse).stream()
                .filter(i -> "Soap".equals(i.getItemName())).findFirst().orElseThrow();
        IllegalArgumentException blocked = assertThrows(IllegalArgumentException.class,
                () -> service.deleteItem(warehouse, soap.getItemId()));
        assertTrue(blocked.getMessage().contains("stock lots"));
        assertTrue(blocked.getMessage().contains("aid kits"));

        SupplyItem typoItem = service.createItem(warehouse,
                new SupplyItem("wdoothpaste", "HYGIENE", "TUBE", "Typo item"));
        service.deleteItem(warehouse, typoItem.getItemId());
        assertTrue(service.getAllItems(warehouse).stream()
                .noneMatch(i -> i.getItemId() == typoItem.getItemId()));
    }

    @Test
    void multiItemDonorPledgeAndWarehouseDeliveryCreateMultipleLotsAtomically() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");
        Account warehouse = TestDatabase.loginSeeded(ctx.accountService(), "warehouse@carelink.com", "warehouse123");
        InventoryService service = ctx.inventoryService();

        SupplyItem rice = service.getActiveItems(donor).stream()
                .filter(i -> "Rice".equals(i.getItemName())).findFirst().orElseThrow();
        SupplyItem milk = service.getActiveItems(donor).stream()
                .filter(i -> "Milk".equals(i.getItemName())).findFirst().orElseThrow();
        SupplyItem blankets = service.getActiveItems(donor).stream()
                .filter(i -> "Blankets".equals(i.getItemName())).findFirst().orElseThrow();

        // Multi-item donor pledge with notes containing ';' and '-'
        DonationDelivery pledge = service.createDonorPledge(donor, List.of(
                new DonationItemLine(rice.getItemId(), 10, "2027-06-01"),
                new DonationItemLine(milk.getItemId(), 5, "2027-01-15"),
                new DonationItemLine(blankets.getItemId(), 4, null)
        ), "Drop-off; gate 2 - call me");
        assertEquals(DonationStatus.EXPECTED, pledge.getStatus());

        List<StockLot> receivedLots = service.receiveExpectedDonationLots(warehouse, pledge.getDonationId());
        assertEquals(3, receivedLots.size());
        assertEquals(rice.getItemId(), receivedLots.get(0).getItemId());
        assertEquals(10, receivedLots.get(0).getQuantityReceived());
        assertEquals("2027-06-01", receivedLots.get(0).getExpiryDate());
        assertEquals(milk.getItemId(), receivedLots.get(1).getItemId());
        assertEquals(5, receivedLots.get(1).getQuantityReceived());
        assertEquals(blankets.getItemId(), receivedLots.get(2).getItemId());
        assertEquals(4, receivedLots.get(2).getQuantityReceived());
        assertEquals(null, receivedLots.get(2).getExpiryDate());

        // Multi-item direct partner delivery
        PartnerOrganization foodBank = service.getActivePartners(warehouse).get(0);
        int lotsBefore = service.getAllLots(warehouse).size();
        List<StockLot> partnerLots = service.recordDonationWithLots(warehouse, null, foodBank.getPartnerId(),
                List.of(
                        new DonationItemLine(rice.getItemId(), 12, "2027-09-01"),
                        new DonationItemLine(blankets.getItemId(), 6, null)
                ), "Partner truck");
        assertEquals(2, partnerLots.size());
        assertEquals(partnerLots.get(0).getDonationId(), partnerLots.get(1).getDonationId());
        assertEquals(foodBank.getPartnerName(), partnerLots.get(0).getSourceName());
        assertEquals(lotsBefore + 2, service.getAllLots(warehouse).size());

        // Atomic validation failure: missing expiry on 2nd line creates 0 lots
        int lotsAfterPartner = service.getAllLots(warehouse).size();
        assertThrows(IllegalArgumentException.class, () -> service.recordDonationWithLots(
                warehouse, donor.getAccountId(), null,
                List.of(
                        new DonationItemLine(blankets.getItemId(), 3, null),
                        new DonationItemLine(milk.getItemId(), 5, null)
                ), "Invalid 2nd line"));
        assertEquals(lotsAfterPartner, service.getAllLots(warehouse).size());
    }

    private static void addReservation(int lotId, int quantity, String status) throws Exception {
        try (Connection conn = DatabaseConnection.getInstance().getConnection()) {
            conn.setAutoCommit(false);
            try {
                int requestId;
                try (PreparedStatement req = conn.prepareStatement(
                        "INSERT INTO assistance_requests (requester_name, request_type, urgency, request_status) VALUES ('Family', 'FOOD', 4, 'APPROVED')",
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
                try (PreparedStatement res = conn.prepareStatement(
                        "INSERT INTO stock_reservations (allocation_id, lot_id, quantity, reservation_status) VALUES (?, ?, ?, ?)")) {
                    res.setInt(1, allocationId);
                    res.setInt(2, lotId);
                    res.setInt(3, quantity);
                    res.setString(4, status);
                    res.executeUpdate();
                }
                conn.commit();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        }
    }

    private static void forceExpiryDate(int lotId, String expiryDate) throws Exception {
        try (Connection conn = DatabaseConnection.getInstance().getConnection();
             PreparedStatement ps = conn.prepareStatement("UPDATE stock_lots SET expiry_date = ? WHERE lot_id = ?")) {
            ps.setString(1, expiryDate);
            ps.setInt(2, lotId);
            ps.executeUpdate();
        }
    }
}
