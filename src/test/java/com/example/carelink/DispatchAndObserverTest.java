package com.example.carelink;

import com.example.carelink.dao.DispatchDAO;
import com.example.carelink.database.DatabaseInitializer;
import com.example.carelink.model.Account;
import com.example.carelink.model.AllocationPlan;
import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.AvailabilitySlot;
import com.example.carelink.model.AvailabilityStatus;
import com.example.carelink.model.Delivery;
import com.example.carelink.model.DispatchLogRow;
import com.example.carelink.model.PartnerOrganization;
import com.example.carelink.model.Permission;
import com.example.carelink.model.RequestLine;
import com.example.carelink.model.RequestType;
import com.example.carelink.model.SupplyItem;
import com.example.carelink.model.Volunteer;
import com.example.carelink.service.CancelDispatch;
import com.example.carelink.service.ConfirmHandoff;
import com.example.carelink.service.FifoAllocation;
import com.example.carelink.service.RetryDispatch;
import com.example.carelink.service.SchedulePickup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DispatchAndObserverTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearProperty() {
        System.clearProperty("carelink.db.url");
        System.clearProperty("carelink.seed.script");
    }

    @Test
    void minimalSeederCreatesOnlyCoordinatorVolunteerDonorAndTwoItemsWithFiveUnitsEach() throws Exception {
        Path dbFile = tempDir.resolve("minimal.db");
        System.setProperty("carelink.db.url", "jdbc:sqlite:" + dbFile.toAbsolutePath());
        System.clearProperty("carelink.seed.script");
        DatabaseInitializer.initialize(DatabaseInitializer.MINIMAL_SEED);
        DatabaseInitializer.initialize(DatabaseInitializer.MINIMAL_SEED); // idempotent on restart

        AppContext ctx = new AppContext();
        Account coordinator = TestDatabase.loginSeeded(ctx.accountService(), "coordinator@carelink.com", "coord123");
        TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");
        TestDatabase.loginSeeded(ctx.accountService(), "volunteer@carelink.com", "volunteer123");

        assertEquals(3, ctx.accountService().getAllAccounts(coordinator).size());
        assertEquals(1, ctx.volunteerService().getAllVolunteers(coordinator).size());
        assertTrue(ctx.dispatchService().findNextAvailableSlotWindow(coordinator).isPresent());

        List<SupplyItem> items = ctx.inventoryService().getAllItems(coordinator);
        assertEquals(2, items.size());
        for (SupplyItem item : items) {
            assertEquals(5, ctx.inventoryService().getTotalUsableQuantity(item.getItemId()));
        }
    }

    @Test
    void commandDemoScheduleWithVolunteerAndCancelAuditsHistoryAndAllowsDispatchStaff() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account coordinator = TestDatabase.loginSeeded(ctx.accountService(), "coordinator@carelink.com", "coord123");
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");
        Account warehouse = TestDatabase.loginSeeded(ctx.accountService(), "warehouse@carelink.com", "warehouse123");
        ctx.permissionService().grant(coordinator, warehouse.getAccountId(), Permission.DISPATCH);

        PartnerOrganization partner = ctx.partnerService().getAllPartners(coordinator).get(0);
        int allocationId = createReservedAllocation(ctx, coordinator, donor, partner.getPartnerId(), "Pasta Pack", 10, 4);

        DispatchDAO.TimeWindow window = ctx.dispatchService().findNextAvailableSlotWindow(warehouse).orElseThrow();
        List<Volunteer> available = ctx.availabilityService().findAvailableVolunteers(
                warehouse, window.startTime(), window.endTime());
        assertFalse(available.isEmpty());
        Volunteer volunteer = available.get(0);

        // Unavailable time window must be rejected before creating a delivery.
        assertThrows(IllegalStateException.class, () -> ctx.dispatchCommandExecutor().execute(
                warehouse, new SchedulePickup(ctx.dispatchService(), allocationId,
                        volunteer.getVolunteerId(), "2099-01-01 08:00", "2099-01-01 09:00")));
        assertTrue(ctx.deliveryService().listAll(warehouse).isEmpty());

        // Schedule via Command pattern with an available volunteer.
        Delivery scheduled = (Delivery) ctx.dispatchCommandExecutor().execute(
                warehouse, new SchedulePickup(ctx.dispatchService(), allocationId,
                        volunteer.getVolunteerId(), window.startTime(), window.endTime()));
        assertEquals("SCHEDULED", scheduled.getStateCode());
        assertEquals(volunteer.getFullName(),
                ctx.dispatchService().getAssignedVolunteerNames(warehouse).get(scheduled.getDeliveryId()));

        List<AvailabilitySlot> slots = ctx.availabilityService()
                .getAvailabilityByVolunteer(coordinator, volunteer.getVolunteerId());
        assertTrue(slots.stream().anyMatch(s -> s.getStatus() == AvailabilityStatus.BOOKED));

        // Cancel via Command pattern -> must also release the volunteer's BOOKED slot back to AVAILABLE.
        Delivery cancelled = (Delivery) ctx.dispatchCommandExecutor().execute(
                warehouse, new CancelDispatch(ctx.dispatchService(), scheduled.getDeliveryId(), "Partner closed early"));
        assertEquals("FAILED", cancelled.getStateCode());
        assertEquals("CANCELLED",
                ctx.dispatchService().getAllocationStatusesByDelivery(warehouse).get(scheduled.getDeliveryId()));

        List<AvailabilitySlot> slotsAfterCancel = ctx.availabilityService()
                .getAvailabilityByVolunteer(coordinator, volunteer.getVolunteerId());
        assertTrue(slotsAfterCancel.stream().noneMatch(s -> s.getStatus() == AvailabilityStatus.BOOKED));
        assertFalse(ctx.availabilityService()
                .findAvailableVolunteers(warehouse, window.startTime(), window.endTime()).isEmpty());

        // Non-coordinator with DISPATCH permission can read dispatch history containing both commands.
        List<DispatchLogRow> history = ctx.dispatchService().getDispatchHistory(warehouse);
        assertEquals(2, history.size());
        assertEquals("CANCEL_DISPATCH", history.get(0).commandName());
        assertEquals("SCHEDULE_PICKUP", history.get(1).commandName());
    }

    @Test
    void observerDemoHandoffUpdatesPartnerInboxAndRequestStatusViewByRequestId() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account coordinator = TestDatabase.loginSeeded(ctx.accountService(), "coordinator@carelink.com", "coord123");
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");

        PartnerOrganization partner = ctx.partnerService().getAllPartners(coordinator).get(0);
        SupplyItem item = ctx.inventoryService().createItem(coordinator,
                new SupplyItem("Canned Soup", "FOOD", "CAN", "Warm soup", true));
        ctx.inventoryService().recordDonationWithLot(coordinator, donor.getAccountId(), null,
                item.getItemId(), 20, LocalDate.now().plusDays(30).toString(), "Lot");

        int requestId = ctx.requestService().submit(coordinator, "Nadia", "01099998888", "Cairo",
                partner.getPartnerId(), RequestType.FOOD, 4, false, "Partner order",
                List.of(new RequestLine(0, 0, item.getItemId(), item.getItemName(), 6)));
        AssistanceRequest approved = ctx.requestService().verifyAndReview(coordinator, requestId);
        assertEquals(AssistanceRequest.Status.APPROVED, approved.status());
        assertEquals("REQUEST_APPROVED", ctx.requestStatusView().getStatus(requestId));

        FifoAllocation fifo = new FifoAllocation();
        AllocationPlan plan = ctx.allocationService().preview(coordinator, fifo);
        ctx.allocationService().apply(coordinator, plan, fifo);
        int allocationId = ctx.allocationService().getAppliedAllocations(coordinator).get(0).allocationId();

        Delivery delivery = (Delivery) ctx.dispatchCommandExecutor().execute(
                coordinator, new SchedulePickup(ctx.dispatchService(), allocationId));
        ctx.dispatchService().pickUp(coordinator, delivery.getDeliveryId());
        ctx.dispatchService().fail(coordinator, delivery.getDeliveryId(), "Traffic delay");
        ctx.dispatchCommandExecutor().execute(coordinator, new RetryDispatch(ctx.dispatchService(), delivery.getDeliveryId()));
        ctx.dispatchService().pickUp(coordinator, delivery.getDeliveryId());
        ctx.dispatchCommandExecutor().execute(coordinator, new ConfirmHandoff(ctx.dispatchService(), delivery.getDeliveryId()));

        // Stock must only be consumed once (20 - 6 = 14).
        assertEquals(14, ctx.inventoryService().getTotalUsableQuantity(item.getItemId()));

        // Parent request transitions to FULFILLED and leaves the Pending Needs report.
        AssistanceRequest fulfilled = ctx.requestService().getRequests(coordinator).stream()
                .filter(r -> r.id() == requestId)
                .findFirst()
                .orElseThrow();
        assertEquals(AssistanceRequest.Status.FULFILLED, fulfilled.status());
        assertTrue(ctx.reportService().getPendingNeedsReport(coordinator).stream()
                .noneMatch(row -> row.requestId() == requestId));

        // RequestStatusView tracks the real requestId (not deliveryId).
        assertEquals("HANDOFF_CONFIRMED", ctx.requestStatusView().getStatus(requestId));
        assertTrue(ctx.requestStatusView().getEntries().stream()
                .anyMatch(e -> e.requestId() == requestId && "HANDOFF_CONFIRMED".equals(e.status())));

        // PartnerInbox persisted notifications for the real partner, including REQUEST_UPDATE and HANDOFF_UPDATE.
        List<DispatchDAO.PartnerNotificationRow> inboxRows =
                ctx.partnerInbox().getPartnerNotificationRows(partner.getPartnerId());
        assertTrue(inboxRows.stream().anyMatch(n -> "REQUEST_UPDATE".equals(n.notificationType())));
        assertTrue(inboxRows.stream().anyMatch(n -> "HANDOFF_UPDATE".equals(n.notificationType())));
        assertTrue(inboxRows.stream().allMatch(n -> n.partnerId() == partner.getPartnerId()));
    }

    @Test
    void observerDemoShortageNotifiesShortageAlertPanelAndHandlesDirectRequestsSafely() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account coordinator = TestDatabase.loginSeeded(ctx.accountService(), "coordinator@carelink.com", "coord123");
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");

        // Direct request (partnerId == null) must not violate notifications CHECK constraint on approve/shortage.
        SupplyItem water = ctx.inventoryService().createItem(coordinator,
                new SupplyItem("Bottled Water", "FOOD", "CASE", "Drinking water", false));
        ctx.inventoryService().recordDonationWithLot(coordinator, donor.getAccountId(), null,
                water.getItemId(), 5, null, "Small stock");

        int directReqId = ctx.requestService().submit(coordinator, "Direct Family", "01011112222", "Giza",
                null, RequestType.FOOD, 5, false, "Urgent water",
                List.of(new RequestLine(0, 0, water.getItemId(), water.getItemName(), 12)));
        ctx.requestService().verifyAndReview(coordinator, directReqId);
        assertEquals("REQUEST_APPROVED", ctx.requestStatusView().getStatus(directReqId));
        assertTrue(ctx.partnerInbox().getPartnerNotificationRows(null).isEmpty());

        FifoAllocation fifo = new FifoAllocation();
        AllocationPlan plan = ctx.allocationService().preview(coordinator, fifo);
        assertEquals(1, plan.unmetNeeds().size());
        assertEquals(7, plan.unmetNeeds().get(0).quantity());

        ctx.allocationService().apply(coordinator, plan, fifo);

        // Live Observer received SHORTAGE_DETECTED event.
        assertEquals(1, ctx.shortageAlertPanel().getCount());
        assertEquals("SHORTAGE_DETECTED", ctx.shortageAlertPanel().getShortages().get(0).eventType());
        assertTrue(ctx.shortageAlertPanel().getShortages().get(0).eventPayload().contains("shortage=7"));

        // Persisted open shortage details match for DeliveriesPage Shortage Alerts tab.
        List<DispatchDAO.OpenShortageRow> openAlerts = ctx.dispatchService().listOpenShortageDetails(coordinator);
        assertEquals(1, openAlerts.size());
        assertEquals(directReqId, openAlerts.get(0).requestId());
        assertEquals(7, openAlerts.get(0).shortageQuantity());

        // Handing off the partial allocation (5 of 12) marks the request PARTIALLY_FULFILLED (still in Pending Needs).
        int partialAllocId = ctx.allocationService().getAppliedAllocations(coordinator).get(0).allocationId();
        Delivery partialDelivery = (Delivery) ctx.dispatchCommandExecutor().execute(
                coordinator, new SchedulePickup(ctx.dispatchService(), partialAllocId));
        ctx.dispatchService().pickUp(coordinator, partialDelivery.getDeliveryId());
        ctx.dispatchCommandExecutor().execute(
                coordinator, new ConfirmHandoff(ctx.dispatchService(), partialDelivery.getDeliveryId()));

        AssistanceRequest partialRequest = ctx.requestService().getRequests(coordinator).stream()
                .filter(r -> r.id() == directReqId)
                .findFirst()
                .orElseThrow();
        assertEquals(AssistanceRequest.Status.PARTIALLY_FULFILLED, partialRequest.status());
        assertTrue(ctx.reportService().getPendingNeedsReport(coordinator).stream()
                .anyMatch(row -> row.requestId() == directReqId));
    }

    private static int createReservedAllocation(AppContext ctx, Account coordinator, Account donor,
                                                Integer partnerId, String itemName, int stockQty, int reqQty)
            throws Exception {
        SupplyItem item = ctx.inventoryService().createItem(coordinator,
                new SupplyItem(itemName, "FOOD", "UNIT", "Test supply", false));
        ctx.inventoryService().recordDonationWithLot(coordinator, donor.getAccountId(), null,
                item.getItemId(), stockQty, null, "Test lot");

        int reqId = ctx.requestService().submit(coordinator, "Test Requester", "01012345678", "Cairo",
                partnerId, RequestType.FOOD, 3, false, "Routine",
                List.of(new RequestLine(0, 0, item.getItemId(), item.getItemName(), reqQty)));
        ctx.requestService().verifyAndReview(coordinator, reqId);

        FifoAllocation fifo = new FifoAllocation();
        AllocationPlan plan = ctx.allocationService().preview(coordinator, fifo);
        ctx.allocationService().apply(coordinator, plan, fifo);
        return ctx.allocationService().getAppliedAllocations(coordinator).get(0).allocationId();
    }
}
