package com.example.carelink;

import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Account;
import com.example.carelink.model.AllocationPlan;
import com.example.carelink.model.AllocationReservationView;
import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.Delivery;
import com.example.carelink.model.DeliveryAction;
import com.example.carelink.model.DeliveryOutcomeSummary;
import com.example.carelink.model.Permission;
import com.example.carelink.model.RequestLine;
import com.example.carelink.model.RequestType;
import com.example.carelink.model.SupplyItem;
import com.example.carelink.service.FifoAllocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeliveryServiceTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearDatabaseProperty() {
        System.clearProperty("carelink.db.url");
    }

    @Test
    void schedulePersistsScheduledDeliveryAndUpdatesViews() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account coordinator = TestDatabase.loginSeeded(ctx.accountService(), "coordinator@carelink.com", "coord123");
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");

        int allocationId = createReservedAllocation(ctx, coordinator, donor, "Rice Bag");

        List<AllocationReservationView> beforeSchedule = ctx.allocationService().getAppliedAllocations(coordinator);
        assertEquals(1, beforeSchedule.size());
        assertEquals("NOT_SCHEDULED", beforeSchedule.get(0).deliveryState());

        Delivery scheduled = ctx.deliveryService().schedule(coordinator, allocationId);
        assertTrue(scheduled.getDeliveryId() > 0);
        assertEquals(allocationId, scheduled.getAllocationId());
        assertEquals("SCHEDULED", scheduled.getStateCode());
        assertNotNull(scheduled.getScheduledAt());
        assertNull(scheduled.getPickedUpAt());
        assertNull(scheduled.getHandedOffAt());
        assertEquals(Set.of(DeliveryAction.PICK_UP, DeliveryAction.FAIL, DeliveryAction.CANCEL),
                scheduled.allowedActions());

        Delivery byId = ctx.deliveryService().getById(coordinator, scheduled.getDeliveryId()).orElseThrow();
        assertEquals("SCHEDULED", byId.getStateCode());
        assertEquals(allocationId, byId.getAllocationId());

        Delivery byAllocation = ctx.deliveryService().getByAllocationId(coordinator, allocationId).orElseThrow();
        assertEquals(scheduled.getDeliveryId(), byAllocation.getDeliveryId());

        assertEquals(1, ctx.deliveryService().listAll(coordinator).size());
        assertEquals(Set.of(DeliveryAction.PICK_UP, DeliveryAction.FAIL, DeliveryAction.CANCEL),
                ctx.deliveryService().getAllowedActions(coordinator, scheduled.getDeliveryId()));

        List<AllocationReservationView> afterSchedule = ctx.allocationService().getAppliedAllocations(coordinator);
        assertEquals("SCHEDULED", afterSchedule.get(0).deliveryState());

        DeliveryOutcomeSummary summary = ctx.reportService().getDeliveryOutcomesReport(coordinator);
        assertEquals(1, summary.totalDeliveries());
        assertEquals(1, summary.scheduledCount());
    }

    @Test
    void scheduleRejectsDuplicateDeliveryForSameAllocation() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account coordinator = TestDatabase.loginSeeded(ctx.accountService(), "coordinator@carelink.com", "coord123");
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");

        int allocationId = createReservedAllocation(ctx, coordinator, donor, "Canned Beans");
        ctx.deliveryService().schedule(coordinator, allocationId);

        assertThrows(IllegalStateException.class, () -> ctx.deliveryService().schedule(coordinator, allocationId));
    }

    @Test
    void scheduleRejectsInvalidUnknownAndNonReservedAllocations() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account coordinator = TestDatabase.loginSeeded(ctx.accountService(), "coordinator@carelink.com", "coord123");
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");

        assertThrows(IllegalArgumentException.class, () -> ctx.deliveryService().schedule(coordinator, 0));
        assertThrows(IllegalArgumentException.class, () -> ctx.deliveryService().schedule(coordinator, 99999));

        int allocationId = createReservedAllocation(ctx, coordinator, donor, "Cooking Oil");
        try (Connection connection = DatabaseConnection.getInstance().getConnection();
             PreparedStatement stmt = connection.prepareStatement(
                     "UPDATE allocations SET allocation_status = 'CANCELLED' WHERE allocation_id = ?")) {
            stmt.setInt(1, allocationId);
            stmt.executeUpdate();
        }

        assertThrows(IllegalStateException.class, () -> ctx.deliveryService().schedule(coordinator, allocationId));
    }

    @Test
    void scheduleEnforcesDispatchPermission() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account coordinator = TestDatabase.loginSeeded(ctx.accountService(), "coordinator@carelink.com", "coord123");
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");
        Account warehouse = TestDatabase.loginSeeded(ctx.accountService(), "warehouse@carelink.com", "warehouse123");

        int allocationId = createReservedAllocation(ctx, coordinator, donor, "Hygiene Soap");

        assertThrows(SecurityException.class, () -> ctx.deliveryService().schedule(warehouse, allocationId));

        ctx.permissionService().grant(coordinator, warehouse.getAccountId(), Permission.DISPATCH);

        Delivery scheduled = ctx.deliveryService().schedule(warehouse, allocationId);
        assertEquals("SCHEDULED", scheduled.getStateCode());
    }

    private static int createReservedAllocation(AppContext ctx, Account coordinator, Account donor,
                                                String itemName) throws Exception {
        SupplyItem item = ctx.inventoryService().createItem(coordinator,
                new SupplyItem(itemName, "FOOD", "UNIT", "Test item", false));
        ctx.inventoryService().recordDonationWithLot(coordinator, donor.getAccountId(), null,
                item.getItemId(), 10, LocalDate.now().plusDays(30).toString(), "Lot 1");

        int requestId = ctx.requestService().submit(coordinator, "Partner Requester", "01012345678", "Cairo", null,
                RequestType.FOOD, 3, false, "Routine need",
                List.of(new RequestLine(0, 0, item.getItemId(), item.getItemName(), 4)));
        AssistanceRequest approved = ctx.requestService().verifyAndReview(coordinator, requestId);
        assertEquals(AssistanceRequest.Status.APPROVED, approved.status());

        FifoAllocation fifo = new FifoAllocation();
        AllocationPlan preview = ctx.allocationService().preview(coordinator, fifo);
        ctx.allocationService().apply(coordinator, preview, fifo);

        return ctx.allocationService().getAppliedAllocations(coordinator).get(0).allocationId();
    }
}
