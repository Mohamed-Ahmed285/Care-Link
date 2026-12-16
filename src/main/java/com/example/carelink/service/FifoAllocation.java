package com.example.carelink.service;

import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.RequestLine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Allocates each item's usable stock to the oldest requests first. */
public final class FifoAllocation implements AllocationPolicy {

    private static final Comparator<Demand> OLDEST_FIRST =
            Comparator.comparing(Demand::createdAt,
                            Comparator.nullsLast(Comparator.<String>naturalOrder()))
                    .thenComparingInt(Demand::requestId)
                    .thenComparingInt(demand -> demand.line().requestItemId());

    @Override
    public String name() {
        return "FIFO";
    }

    @Override
    public Map<Integer, Integer> selectQuantities(
            List<AssistanceRequest> requests,
            Map<Integer, Integer> usableStockByItem) {
        Map<Integer, List<Demand>> demandByItem = new LinkedHashMap<>();
        for (AssistanceRequest request : requests) {
            for (RequestLine line : request.lines()) {
                demandByItem.computeIfAbsent(line.itemId(), ignored -> new ArrayList<>())
                        .add(new Demand(request.id(), request.createdAt(), line));
            }
        }

        Map<Integer, Integer> selected = new LinkedHashMap<>();
        for (Map.Entry<Integer, List<Demand>> entry : demandByItem.entrySet()) {
            List<Demand> itemDemand = entry.getValue();
            itemDemand.sort(OLDEST_FIRST);

            int remainingStock = Math.max(0, usableStockByItem.getOrDefault(entry.getKey(), 0));
            for (Demand demand : itemDemand) {
                int allocated = Math.min(demand.line().quantity(), remainingStock);
                selected.put(demand.line().requestItemId(), allocated);
                remainingStock -= allocated;
            }
        }

        // Keep the insertion order visible to AllocationPlanner while preventing callers
        // from changing a policy's decisions after selection.
        return Collections.unmodifiableMap(selected);
    }

    private record Demand(int requestId, String createdAt, RequestLine line) {
    }
}
