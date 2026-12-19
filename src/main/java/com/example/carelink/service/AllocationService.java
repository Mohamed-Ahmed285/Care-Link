package com.example.carelink.service;

import com.example.carelink.dao.AllocationDAO;
import com.example.carelink.dao.AssistanceRequestDAO;
import com.example.carelink.dao.RequestKitDAO;
import com.example.carelink.dao.ShortageAlertDAO;
import com.example.carelink.dao.StockLotDAO;
import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Account;
import com.example.carelink.model.AllocationPlan;
import com.example.carelink.model.AllocationReservationView;
import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.Permission;
import com.example.carelink.model.RequestKitLine;
import com.example.carelink.model.RequestLine;
import com.example.carelink.model.Role;
import com.example.carelink.model.ShortageAlert;
import com.example.carelink.model.StockLot;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Strategy context for policy previews and atomic stock reservation. */
public class AllocationService {

    private final AssistanceRequestService requests;
    private final AssistanceRequestDAO requestDAO;
    private final AllocationDAO allocationDAO;
    private final StockLotDAO stock;
    private final AllocationPlanner planner;
    private final ShortageAlertDAO shortageAlertDAO;
    private final RequestKitDAO requestKitDAO;
    private final AidKitService aidKitService;
    private final PermissionService permissions;
    private final ReliefEventPublisher reliefEventPublisher;

    public AllocationService(AssistanceRequestService requests, AssistanceRequestDAO requestDAO,
                             AllocationDAO allocationDAO, StockLotDAO stock, AllocationPlanner planner,
                             ShortageAlertDAO shortageAlertDAO, RequestKitDAO requestKitDAO,
                             AidKitService aidKitService, PermissionService permissions) {
        this(requests, requestDAO, allocationDAO, stock, planner, shortageAlertDAO,
                requestKitDAO, aidKitService, permissions, null);
    }

    public AllocationService(AssistanceRequestService requests, AssistanceRequestDAO requestDAO,
                             AllocationDAO allocationDAO, StockLotDAO stock, AllocationPlanner planner,
                             ShortageAlertDAO shortageAlertDAO, RequestKitDAO requestKitDAO,
                             AidKitService aidKitService, PermissionService permissions,
                             ReliefEventPublisher reliefEventPublisher) {
        this.requests = requests;
        this.requestDAO = requestDAO;
        this.allocationDAO = allocationDAO;
        this.stock = stock;
        this.planner = planner;
        this.shortageAlertDAO = shortageAlertDAO;
        this.requestKitDAO = requestKitDAO;
        this.aidKitService = aidKitService;
        this.permissions = permissions;
        this.reliefEventPublisher = reliefEventPublisher;
    }

    /**
     * Re-expands Aid Kits on approved requests that do not yet have any allocation,
     * so sub-kit edits propagate into previews while existing reservations stay frozen.
     */
    public void syncPendingKitDemand(Account account) throws SQLException {
        permissions.requirePermission(account, Permission.REVIEW, "Review permission is required.");
        List<RequestKitLine> pendingKits = requestKitDAO.findUnallocatedApprovedRequestKits();
        if (pendingKits.isEmpty()) {
            return;
        }
        Map<Integer, Map<Integer, Integer>> expandedByRequest = new LinkedHashMap<>();
        for (RequestKitLine kitLine : pendingKits) {
            Map<Integer, Integer> expanded = aidKitService.expandKitToItemIds(kitLine.kitId(), kitLine.quantity());
            Map<Integer, Integer> requestTotals =
                    expandedByRequest.computeIfAbsent(kitLine.requestId(), ignored -> new LinkedHashMap<>());
            for (Map.Entry<Integer, Integer> entry : expanded.entrySet()) {
                requestTotals.merge(entry.getKey(), entry.getValue(), Integer::sum);
            }
        }
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            try {
                for (Map.Entry<Integer, Map<Integer, Integer>> entry : expandedByRequest.entrySet()) {
                    requestKitDAO.syncExpandedItems(connection, entry.getKey(), entry.getValue());
                }
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            }
        }
    }

    public AllocationPlan preview(Account account, AllocationPolicy policy) throws SQLException {
        if (policy == null) {
            throw new IllegalArgumentException("Select an allocation policy.");
        }
        syncPendingKitDemand(account);
        List<AssistanceRequest> approved = requests.getApprovedRequests(account);
        Map<Integer, Integer> committed = allocationDAO.getReservedOrConsumedByRequestItem();
        List<AssistanceRequest> remainingDemand = withRemainingDemand(approved, committed);
        Map<Integer, Integer> usableStock = stock.getUsableStockByItem(LocalDate.now().toString());
        Map<Integer, Integer> selected = policy.selectQuantities(remainingDemand, usableStock);
        List<RequestLine> demand = remainingDemand.stream()
                .map(AssistanceRequest::lines)
                .flatMap(List::stream)
                .toList();
        return planner.plan(demand, selected);
    }

    public Map<Integer, Integer> getCommittedQuantities(Account account) throws SQLException {
        permissions.requirePermission(account, Permission.REVIEW, "Review permission is required.");
        return allocationDAO.getReservedOrConsumedByRequestItem();
    }

    public List<AllocationReservationView> getAppliedAllocations(Account account) throws SQLException {
        boolean isWarehouse = account != null && account.isActive() && account.getRole() == Role.WAREHOUSE_STAFF;
        if (!isWarehouse && !permissions.hasPermission(account, Permission.DISPATCH)) {
            permissions.requirePermission(account, Permission.REVIEW,
                    "Review permission, dispatch permission, or warehouse staff role is required.");
        }
        return allocationDAO.listAppliedAllocations();
    }

    public List<ShortageAlert> getOpenShortageAlerts(Account account) throws SQLException {
        if (!permissions.hasPermission(account, Permission.DISPATCH)) {
            permissions.requirePermission(account, Permission.REVIEW,
                    "Review or dispatch permission is required.");
        }
        return shortageAlertDAO.listOpenAlerts();
    }

    /**
     * Applies the exact lot-level preview shown to the coordinator. All plans,
     * allocations, reservations, and shortage alerts are written in one transaction,
     * and shortage events are emitted after commit.
     */
    public void apply(Account account, AllocationPlan plan, AllocationPolicy policy) throws SQLException {
        permissions.requirePermission(account, Permission.REVIEW, "Review permission is required to apply a plan.");
        if (plan == null || policy == null) {
            throw new IllegalArgumentException("Preview an allocation plan before applying it.");
        }
        if (plan.lines().isEmpty()) {
            throw new IllegalArgumentException("There are no stock allocations to apply.");
        }

        List<RecordedShortage> recordedShortages;
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            try {
                recordedShortages = persistPlan(connection, account, plan, policy.name());
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            }
        }

        for (RecordedShortage shortage : recordedShortages) {
            String payload = "requestId=" + shortage.requestId()
                    + ";requestItemId=" + shortage.requestItemId()
                    + ";item=" + shortage.itemName()
                    + ";requested=" + shortage.requestedQuantity()
                    + ";available=" + shortage.availableQuantity()
                    + ";shortage=" + shortage.shortageQuantity()
                    + ";policy=" + policy.name();
            if (reliefEventPublisher != null) {
                reliefEventPublisher.publish("SHORTAGE_DETECTED", "SHORTAGE_ALERT", shortage.alertId(), payload);
            } else {
                shortageAlertDAO.insertShortageEvent(shortage.alertId(), payload);
            }
        }
    }

    /**
     * Releases all active stock reservations for an unscheduled {@code RESERVED} allocation
     * and marks the allocation {@code RELEASED}.
     */
    public void releaseAllocation(Account account, int allocationId) throws SQLException {
        permissions.requirePermission(account, Permission.REVIEW,
                "Review permission is required to release a reservation.");
        if (allocationId <= 0) {
            throw new IllegalArgumentException("Allocation id must be positive.");
        }

        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            try {
                String status = allocationDAO.findAllocationStatus(connection, allocationId)
                        .orElseThrow(() -> new IllegalArgumentException("Allocation not found: " + allocationId));
                if (!"RESERVED".equals(status)) {
                    throw new IllegalStateException(
                            "Only a RESERVED allocation can be released (current status: " + status + ").");
                }
                if (allocationDAO.hasDelivery(connection, allocationId)) {
                    throw new IllegalStateException(
                            "Cannot release an allocation that already has a delivery; cancel the delivery instead.");
                }
                allocationDAO.releaseActiveReservations(connection, allocationId);
                allocationDAO.updateAllocationStatus(connection, allocationId, "RELEASED");
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            }
        }
    }

    private List<RecordedShortage> persistPlan(Connection connection, Account account,
                                               AllocationPlan plan, String policyName)
            throws SQLException {
        Map<Integer, RequestLine> currentLines = new HashMap<>();
        for (AssistanceRequest request : requestDAO.list(connection, true)) {
            for (RequestLine line : request.lines()) {
                currentLines.put(line.requestItemId(), line);
            }
        }

        Map<Integer, Integer> committed = allocationDAO.getReservedOrConsumedByRequestItem(connection);
        Map<Integer, Integer> demandAtPreview = new HashMap<>();
        Map<Integer, Integer> selectedByRequestItem = new HashMap<>();
        Map<Integer, Integer> selectedByLot = new HashMap<>();
        Map<Integer, Integer> itemByLot = new HashMap<>();
        Map<Integer, List<AllocationPlan.Line>> linesByRequest = new LinkedHashMap<>();
        Set<PlanLotKey> uniquePlanLines = new HashSet<>();

        for (AllocationPlan.Line line : plan.lines()) {
            RequestLine previewLine = line.requestLine();
            if (previewLine == null || previewLine.requestItemId() <= 0 || line.lotId() <= 0 || line.quantity() <= 0) {
                throw stalePlan("The preview contains an invalid allocation line.");
            }
            if (!uniquePlanLines.add(new PlanLotKey(previewLine.requestItemId(), line.lotId()))) {
                throw stalePlan("The preview contains the same request item and stock lot more than once.");
            }
            Integer priorPreviewDemand = demandAtPreview.putIfAbsent(
                    previewLine.requestItemId(), previewLine.quantity());
            if (priorPreviewDemand != null && priorPreviewDemand != previewLine.quantity()) {
                throw stalePlan("The preview contains inconsistent demand for one request item.");
            }

            RequestLine currentLine = currentLines.get(previewLine.requestItemId());
            if (currentLine == null
                    || currentLine.requestId() != previewLine.requestId()
                    || currentLine.itemId() != previewLine.itemId()) {
                throw stalePlan("A request changed after preview. Refresh the allocation plan.");
            }

            selectedByRequestItem.merge(currentLine.requestItemId(), line.quantity(), Integer::sum);
            selectedByLot.merge(line.lotId(), line.quantity(), Integer::sum);
            Integer previousItemId = itemByLot.putIfAbsent(line.lotId(), currentLine.itemId());
            if (previousItemId != null && previousItemId != currentLine.itemId()) {
                throw stalePlan("The preview assigns different items from the same stock lot.");
            }
            linesByRequest.computeIfAbsent(currentLine.requestId(), ignored -> new ArrayList<>()).add(line);
        }

        for (Map.Entry<Integer, Integer> selected : selectedByRequestItem.entrySet()) {
            RequestLine currentLine = currentLines.get(selected.getKey());
            int alreadyCommitted = committed.getOrDefault(selected.getKey(), 0);
            int remainingDemand = currentLine.quantity() - alreadyCommitted;
            if (remainingDemand < 0 || demandAtPreview.get(selected.getKey()) != remainingDemand
                    || selected.getValue() > remainingDemand) {
                throw stalePlan("Request demand changed or was already reserved. Refresh the allocation plan.");
            }
        }

        Map<Integer, StockLot> currentLots = new HashMap<>();
        for (Map.Entry<Integer, Integer> selected : selectedByLot.entrySet()) {
            Optional<StockLot> found = stock.getById(connection, selected.getKey());
            StockLot lot = found.orElseThrow(() -> stalePlan("A stock lot no longer exists. Refresh the plan."));
            if (lot.getUsableQuantity() < selected.getValue()) {
                throw stalePlan("Stock changed since preview. Refresh the allocation plan and try again.");
            }
            currentLots.put(selected.getKey(), lot);
        }
        for (AllocationPlan.Line line : plan.lines()) {
            StockLot lot = currentLots.get(line.lotId());
            if (lot.getItemId() != line.requestLine().itemId()) {
                throw stalePlan("A stock lot no longer matches the requested item. Refresh the plan.");
            }
        }

        for (Map.Entry<Integer, List<AllocationPlan.Line>> requestLines : linesByRequest.entrySet()) {
            int requestId = requestLines.getKey();
            int planId = allocationDAO.insertAppliedPlan(connection, requestId, policyName, account.getAccountId());
            int allocationId = allocationDAO.insertReservedAllocation(connection, requestId, planId, policyName);
            for (AllocationPlan.Line line : requestLines.getValue()) {
                allocationDAO.insertPlanLine(connection, planId, line.requestLine().requestItemId(),
                        line.lotId(), line.quantity());
                allocationDAO.insertActiveReservation(connection, allocationId, line.lotId(), line.quantity());
            }
        }

        return recordShortageAlerts(connection, plan, selectedByRequestItem);
    }

    private List<RecordedShortage> recordShortageAlerts(Connection connection, AllocationPlan plan,
                                                       Map<Integer, Integer> selectedByRequestItem)
            throws SQLException {
        Set<Integer> unmetRequestItemIds = new HashSet<>();
        for (AllocationPlan.UnmetNeed unmet : plan.unmetNeeds()) {
            if (unmet.requestLine() != null && unmet.quantity() > 0) {
                unmetRequestItemIds.add(unmet.requestLine().requestItemId());
            }
        }

        for (Integer requestItemId : selectedByRequestItem.keySet()) {
            if (!unmetRequestItemIds.contains(requestItemId)) {
                shortageAlertDAO.resolveOpenAlertsForRequestItem(connection, requestItemId);
            }
        }

        List<RecordedShortage> recorded = new ArrayList<>();
        for (AllocationPlan.UnmetNeed unmet : plan.unmetNeeds()) {
            RequestLine line = unmet.requestLine();
            int shortage = unmet.quantity();
            if (line == null || shortage <= 0) {
                continue;
            }
            int requested = line.quantity();
            int available = requested - shortage;
            if (requested <= 0 || available < 0) {
                continue;
            }
            shortageAlertDAO.resolveOpenAlertsForRequestItem(connection, line.requestItemId());
            int alertId = shortageAlertDAO.insertOpenAlert(
                    connection, line.requestItemId(), available, requested, shortage);
            recorded.add(new RecordedShortage(
                    alertId,
                    line.requestId(),
                    line.requestItemId(),
                    line.itemName(),
                    available,
                    requested,
                    shortage));
        }
        return recorded;
    }

    private List<AssistanceRequest> withRemainingDemand(List<AssistanceRequest> approved,
                                                        Map<Integer, Integer> committed) {
        List<AssistanceRequest> remainingRequests = new ArrayList<>();
        for (AssistanceRequest request : approved) {
            List<RequestLine> remainingLines = request.lines().stream()
                    .map(line -> {
                        int quantity = line.quantity() - committed.getOrDefault(line.requestItemId(), 0);
                        return quantity > 0
                                ? new RequestLine(line.requestItemId(), line.requestId(), line.itemId(),
                                        line.itemName(), quantity)
                                : null;
                    })
                    .filter(line -> line != null)
                    .toList();
            if (!remainingLines.isEmpty()) {
                remainingRequests.add(new AssistanceRequest(request.id(), request.requester(), request.phone(),
                        request.address(), request.partnerId(), request.partnerName(), request.type(),
                        request.urgency(), request.refrigerated(), request.details(), request.status(),
                        request.rejectionReason(), request.createdAt(), remainingLines));
            }
        }
        return remainingRequests;
    }

    private IllegalStateException stalePlan(String message) {
        return new StalePlanException(message);
    }

    public static final class StalePlanException extends IllegalStateException {
        public StalePlanException(String message) {
            super(message);
        }
    }

    private record PlanLotKey(int requestItemId, int lotId) {
    }

    private record RecordedShortage(
            int alertId,
            int requestId,
            int requestItemId,
            String itemName,
            int availableQuantity,
            int requestedQuantity,
            int shortageQuantity
    ) {
    }
}
