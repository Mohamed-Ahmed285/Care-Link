package com.example.carelink;

import com.example.carelink.model.Account;
import com.example.carelink.model.AllocationPlan;
import com.example.carelink.model.AllocationReservationView;
import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.LotStatus;
import com.example.carelink.model.RequestLine;
import com.example.carelink.model.RequestType;
import com.example.carelink.model.StockLot;
import com.example.carelink.model.SupplyItem;
import com.example.carelink.service.AllocationService;
import com.example.carelink.service.FairShareAllocation;
import com.example.carelink.service.FifoAllocation;
import com.example.carelink.service.UrgencyFirstAllocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AllocationServiceTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearProperty() {
        System.clearProperty("carelink.db.url");
    }

    @Test
    void fifoAndUrgencyFirstAllocateExpectedQuantitiesAndLots() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account coordinator = TestDatabase.loginSeeded(ctx.accountService(), "coordinator@carelink.com", "coord123");
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");

        SupplyItem formula = ctx.inventoryService().createItem(coordinator,
                new SupplyItem("Baby Formula", "FOOD", "CAN", "Infant formula", true));
        StockLot soonLot = ctx.inventoryService().recordDonationWithLot(coordinator, donor.getAccountId(), null,
                formula.getItemId(), 5, LocalDate.now().plusDays(10).toString(), "Lot A");
        StockLot laterLot = ctx.inventoryService().recordDonationWithLot(coordinator, donor.getAccountId(), null,
                formula.getItemId(), 7, LocalDate.now().plusDays(40).toString(), "Lot B");

        int olderLowUrgencyId = submitAndApprove(ctx, coordinator, "Older Requester", 2, formula, 10);
        int newerHighUrgencyId = submitAndApprove(ctx, coordinator, "Urgent Requester", 5, formula, 10);

        AllocationPlan fifo = ctx.allocationService().preview(coordinator, new FifoAllocation());
        assertEquals(Map.of(olderLowUrgencyId, 10, newerHighUrgencyId, 2), totalsByRequest(fifo));
        assertEquals(List.of(soonLot.getLotId(), laterLot.getLotId()),
                fifo.lines().stream()
                        .filter(l -> l.requestLine().requestId() == olderLowUrgencyId)
                        .map(AllocationPlan.Line::lotId)
                        .toList());
        assertEquals(1, fifo.unmetNeeds().size());
        assertEquals(newerHighUrgencyId, fifo.unmetNeeds().get(0).requestLine().requestId());
        assertEquals(8, fifo.unmetNeeds().get(0).quantity());

        AllocationPlan urgency = ctx.allocationService().preview(coordinator, new UrgencyFirstAllocation());
        assertEquals(Map.of(newerHighUrgencyId, 10, olderLowUrgencyId, 2), totalsByRequest(urgency));
        assertEquals(1, urgency.unmetNeeds().size());
        assertEquals(olderLowUrgencyId, urgency.unmetNeeds().get(0).requestLine().requestId());
        assertEquals(8, urgency.unmetNeeds().get(0).quantity());

        AllocationPlan fairShare = ctx.allocationService().preview(coordinator, new FairShareAllocation());
        assertEquals(Map.of(olderLowUrgencyId, 6, newerHighUrgencyId, 6), totalsByRequest(fairShare));
        assertEquals(List.of(soonLot.getLotId(), laterLot.getLotId()),
                fairShare.lines().stream()
                        .filter(l -> l.requestLine().requestId() == olderLowUrgencyId)
                        .map(AllocationPlan.Line::lotId)
                        .toList());
        assertEquals(Map.of(olderLowUrgencyId, 4, newerHighUrgencyId, 4), unmetByRequest(fairShare));
    }

    @Test
    void fairShareRedistributesSurplusHandlesRemainderAndPersists() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account coordinator = TestDatabase.loginSeeded(ctx.accountService(), "coordinator@carelink.com", "coord123");
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");

        SupplyItem rice = ctx.inventoryService().createItem(coordinator,
                new SupplyItem("Basmati Rice", "FOOD", "KG", "Dry rice", true));
        ctx.inventoryService().recordDonationWithLot(coordinator, donor.getAccountId(), null,
                rice.getItemId(), 12, LocalDate.now().plusDays(60).toString(), "Rice lot");

        // 12 units across [2, 10, 10] -> [2, 5, 5] (no wasted units from the smaller request).
        int smallReqId = submitAndApprove(ctx, coordinator, "Small Family", 2, rice, 2);
        int secondReqId = submitAndApprove(ctx, coordinator, "Large Family A", 3, rice, 10);
        int thirdReqId = submitAndApprove(ctx, coordinator, "Large Family B", 5, rice, 10);

        FairShareAllocation fairShare = new FairShareAllocation();
        AllocationPlan surplusPlan = ctx.allocationService().preview(coordinator, fairShare);
        assertEquals(Map.of(smallReqId, 2, secondReqId, 5, thirdReqId, 5), totalsByRequest(surplusPlan));
        assertEquals(Map.of(secondReqId, 5, thirdReqId, 5), unmetByRequest(surplusPlan));

        // Add an odd-remainder case on a second item: 11 units across [10, 10] -> [6, 5] favoring the older request.
        SupplyItem blankets = ctx.inventoryService().createItem(coordinator,
                new SupplyItem("Wool Blankets", "SHELTER", "PIECE", "Warm blankets", false));
        ctx.inventoryService().recordDonationWithLot(coordinator, donor.getAccountId(), null,
                blankets.getItemId(), 11, null, "Blanket lot");
        int olderBlanketReq = submitAndApprove(ctx, coordinator, "Older Shelter", 1, blankets, 10);
        int newerBlanketReq = submitAndApprove(ctx, coordinator, "Newer Shelter", 5, blankets, 10);

        AllocationPlan combinedPlan = ctx.allocationService().preview(coordinator, fairShare);
        assertEquals(Map.of(
                smallReqId, 2,
                secondReqId, 5,
                thirdReqId, 5,
                olderBlanketReq, 6,
                newerBlanketReq, 5
        ), totalsByRequest(combinedPlan));

        ctx.allocationService().apply(coordinator, combinedPlan, fairShare);
        List<AllocationReservationView> applied = ctx.allocationService().getAppliedAllocations(coordinator);
        assertEquals(5, applied.size());
        assertTrue(applied.stream().allMatch(r -> "FAIR_SHARE".equals(r.policyName())
                && "ACTIVE".equals(r.reservationStatus())));
    }

    @Test
    void applyPersistsReservationsAndSubtractsCommittedDemand() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account coordinator = TestDatabase.loginSeeded(ctx.accountService(), "coordinator@carelink.com", "coord123");
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");

        SupplyItem formula = ctx.inventoryService().createItem(coordinator,
                new SupplyItem("Baby Formula", "FOOD", "CAN", "Infant formula", true));
        StockLot lot = ctx.inventoryService().recordDonationWithLot(coordinator, donor.getAccountId(), null,
                formula.getItemId(), 12, LocalDate.now().plusDays(15).toString(), "Initial lot");

        int req1 = submitAndApprove(ctx, coordinator, "Requester One", 2, formula, 10);
        int req2 = submitAndApprove(ctx, coordinator, "Requester Two", 5, formula, 10);

        UrgencyFirstAllocation urgency = new UrgencyFirstAllocation();
        AllocationPlan plan = ctx.allocationService().preview(coordinator, urgency);
        ctx.allocationService().apply(coordinator, plan, urgency);

        List<AllocationReservationView> applied = ctx.allocationService().getAppliedAllocations(coordinator);
        assertEquals(2, applied.size());
        assertTrue(applied.stream().anyMatch(r -> r.requestId() == req2
                && r.allocatedQuantity() == 10 && r.lotId() == lot.getLotId()
                && "URGENCY_FIRST".equals(r.policyName()) && "ACTIVE".equals(r.reservationStatus())));
        assertTrue(applied.stream().anyMatch(r -> r.requestId() == req1
                && r.allocatedQuantity() == 2 && r.lotId() == lot.getLotId()));

        // A second preview only sees the remaining 8 units for req1 (and 0 usable stock).
        AllocationPlan afterApply = ctx.allocationService().preview(coordinator, urgency);
        assertTrue(afterApply.lines().isEmpty());
        assertEquals(1, afterApply.unmetNeeds().size());
        assertEquals(req1, afterApply.unmetNeeds().get(0).requestLine().requestId());
        assertEquals(8, afterApply.unmetNeeds().get(0).quantity());
    }

    @Test
    void applyThrowsStalePlanAndRollsBackWhenLotBecomesUnavailable() throws Exception {
        AppContext ctx = TestDatabase.init(tempDir);
        Account coordinator = TestDatabase.loginSeeded(ctx.accountService(), "coordinator@carelink.com", "coord123");
        Account donor = TestDatabase.loginSeeded(ctx.accountService(), "donor@carelink.com", "donor123");

        SupplyItem formula = ctx.inventoryService().createItem(coordinator,
                new SupplyItem("Baby Formula", "FOOD", "CAN", "Infant formula", true));
        StockLot lot = ctx.inventoryService().recordDonationWithLot(coordinator, donor.getAccountId(), null,
                formula.getItemId(), 10, LocalDate.now().plusDays(15).toString(), "Lot");

        submitAndApprove(ctx, coordinator, "Requester One", 4, formula, 6);

        FifoAllocation fifo = new FifoAllocation();
        AllocationPlan preview = ctx.allocationService().preview(coordinator, fifo);
        assertEquals(1, preview.lines().size());

        // Mark lot damaged before applying the preview.
        ctx.inventoryService().updateLotStatus(coordinator, lot.getLotId(), LotStatus.DAMAGED);

        assertThrows(AllocationService.StalePlanException.class,
                () -> ctx.allocationService().apply(coordinator, preview, fifo));
        assertTrue(ctx.allocationService().getAppliedAllocations(coordinator).isEmpty());
        assertTrue(ctx.allocationService().getCommittedQuantities(coordinator).isEmpty());
    }

    private static int submitAndApprove(AppContext ctx, Account coordinator, String requester,
                                        int urgency, SupplyItem item, int quantity) throws Exception {
        int id = ctx.requestService().submit(coordinator, requester, "01012345678", "Cairo", null,
                RequestType.FOOD, urgency, false, "Urgency " + urgency,
                List.of(new RequestLine(0, 0, item.getItemId(), item.getItemName(), quantity)));
        AssistanceRequest reviewed = ctx.requestService().verifyAndReview(coordinator, id);
        assertEquals(AssistanceRequest.Status.APPROVED, reviewed.status());
        return id;
    }

    private static Map<Integer, Integer> totalsByRequest(AllocationPlan plan) {
        return plan.lines().stream().collect(
                java.util.stream.Collectors.groupingBy(
                        line -> line.requestLine().requestId(),
                        java.util.stream.Collectors.summingInt(AllocationPlan.Line::quantity)));
    }

    private static Map<Integer, Integer> unmetByRequest(AllocationPlan plan) {
        return plan.unmetNeeds().stream().collect(
                java.util.stream.Collectors.groupingBy(
                        need -> need.requestLine().requestId(),
                        java.util.stream.Collectors.summingInt(AllocationPlan.UnmetNeed::quantity)));
    }
}
