package com.example.carelink.service;

import com.example.carelink.model.AllocationPlan;
import com.example.carelink.model.RequestLine;
import com.example.carelink.model.StockLot;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class AllocationPlanBuilder {
    private final Map<Integer, RequestLine> demands = new LinkedHashMap<>();
    private final Map<Integer, Integer> assignedByRequestLine = new LinkedHashMap<>();
    private final Map<Integer, Integer> assignedByLot = new LinkedHashMap<>();
    private final List<AllocationPlan.Line> lines = new ArrayList<>();

    public AllocationPlanBuilder(List<RequestLine> demand) {
        for (RequestLine line : demand) {
            if (line.requestItemId() <= 0 || line.quantity() <= 0
                    || demands.putIfAbsent(line.requestItemId(), line) != null) {
                throw new IllegalArgumentException("Demand must contain distinct saved request items with positive quantities.");
            }
        }
    }

    public void addLine(int requestItemId, StockLot lot, int quantity) {
        RequestLine demand = demands.get(requestItemId);
        if (demand == null || lot.getLotId() <= 0 || demand.itemId() != lot.getItemId() || quantity <= 0) {
            throw new IllegalArgumentException("Plan lines must match a request item and lot with a positive quantity.");
        }
        int alreadyAssigned = assignedByRequestLine.getOrDefault(requestItemId, 0);
        int lotAssigned = assignedByLot.getOrDefault(lot.getLotId(), 0);
        // Check the running totals across splits and across requests sharing this lot.
        if (quantity > demand.quantity() - alreadyAssigned || quantity > lot.getUsableQuantity() - lotAssigned) {
            throw new IllegalArgumentException("Plan quantity exceeds request demand or usable lot stock.");
        }

        assignedByRequestLine.put(requestItemId, alreadyAssigned + quantity);
        assignedByLot.put(lot.getLotId(), lotAssigned + quantity);
        lines.add(new AllocationPlan.Line(demand, lot.getLotId(), lot.getExpiryDate(), quantity));
    }

    public AllocationPlan build() {
        List<AllocationPlan.UnmetNeed> unmet = new ArrayList<>();
        for (RequestLine demand : demands.values()) {
            // A line with no allocation still counts toward unmet demand.
            int remaining = demand.quantity() - assignedByRequestLine.getOrDefault(demand.requestItemId(), 0);
            if (remaining > 0) {
                unmet.add(new AllocationPlan.UnmetNeed(demand, remaining));
            }
        }
        return new AllocationPlan(lines, unmet);
    }
}
