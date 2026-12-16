package com.example.carelink.service;

import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.RequestLine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Allocates each item's usable stock to the most urgent requests first. */
public final class UrgencyFirstAllocation implements AllocationPolicy {

    private static final Comparator<Demand> PRIORITY_ORDER =
            Comparator.comparingInt(Demand::urgency).reversed()
                    .thenComparing(Demand::createdAt,
                            Comparator.nullsLast(Comparator.<String>naturalOrder()))
                    .thenComparingInt(Demand::requestId)
                    .thenComparingInt(demand -> demand.line().requestItemId());

    @Override
    public String name() {
        return "URGENCY_FIRST";
    }

    @Override
    public Map<Integer, Integer> selectQuantities(
            List<AssistanceRequest> requests,
            Map<Integer, Integer> usableStockByItem) {
        Map<Integer, List<Demand>> demandByItem = new LinkedHashMap<>();
        for (AssistanceRequest request : requests) {
            for (RequestLine line : request.lines()) {
                demandByItem.computeIfAbsent(line.itemId(), ignored -> new ArrayList<>())
                        .add(new Demand(request.id(), request.urgency(), request.createdAt(), line));
            }
        }

        Map<Integer, Integer> selected = new LinkedHashMap<>();
        for (Map.Entry<Integer, List<Demand>> entry : demandByItem.entrySet()) {
            List<Demand> itemDemand = entry.getValue();
            itemDemand.sort(PRIORITY_ORDER);

            int remainingStock = Math.max(0, usableStockByItem.getOrDefault(entry.getKey(), 0));
            for (Demand demand : itemDemand) {
                int allocated = Math.min(demand.line().quantity(), remainingStock);
                selected.put(demand.line().requestItemId(), allocated);
                remainingStock -= allocated;
            }
        }

        // Keep the strategy's priority order visible to AllocationPlanner.
        return Collections.unmodifiableMap(selected);
    }

    private record Demand(int requestId, int urgency, String createdAt, RequestLine line) {
    }
}
