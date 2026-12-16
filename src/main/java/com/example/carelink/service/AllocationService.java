package com.example.carelink.service;

import com.example.carelink.dao.AllocationDAO;
import com.example.carelink.dao.AssistanceRequestDAO;
import com.example.carelink.dao.StockLotDAO;
import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Account;
import com.example.carelink.model.AllocationPlan;
import com.example.carelink.model.AllocationReservationView;
import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.Permission;
import com.example.carelink.model.RequestLine;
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
    private final PermissionService permissions;

    public AllocationService(AssistanceRequestService requests, AssistanceRequestDAO requestDAO,
                             AllocationDAO allocationDAO, StockLotDAO stock, AllocationPlanner planner,
                             PermissionService permissions) {
        this.requests = requests;
        this.requestDAO = requestDAO;
        this.allocationDAO = allocationDAO;
        this.stock = stock;
        this.planner = planner;
        this.permissions = permissions;
    }

    public AllocationPlan preview(Account account, AllocationPolicy policy) throws SQLException {
        if (policy == null) {
            throw new IllegalArgumentException("Select an allocation policy.");
        }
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
        permissions.requirePermission(account, Permission.REVIEW, "Review permission is required.");
        return allocationDAO.listAppliedAllocations();
    }

    /**
     * Applies the exact lot-level preview shown to the coordinator. All plans,
     * allocations, and reservations are written in one transaction.
     */
    public void apply(Account account, AllocationPlan plan, AllocationPolicy policy) throws SQLException {
        permissions.requirePermission(account, Permission.REVIEW, "Review permission is required to apply a plan.");
        if (plan == null || policy == null) {
            throw new IllegalArgumentException("Preview an allocation plan before applying it.");
        }
        if (plan.lines().isEmpty()) {
            throw new IllegalArgumentException("There are no stock allocations to apply.");
        }

        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            try {
                persistPlan(connection, account, plan, policy.name());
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

    private void persistPlan(Connection connection, Account account, AllocationPlan plan, String policyName)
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
}
