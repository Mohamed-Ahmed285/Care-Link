package com.example.carelink.service;

import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.RequestLine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Splits each item's usable stock equally across competing requests, ordered by request age.
 * Any surplus from smaller requests is redistributed among remaining unsatisfied requests,
 * and indivisible remainder units go one-by-one to the oldest unsatisfied requests.
 */
public final class FairShareAllocation implements AllocationPolicy {

    private static final Comparator<Demand> OLDEST_FIRST =
            Comparator.comparing(Demand::createdAt,
                            Comparator.nullsLast(Comparator.<String>naturalOrder()))
                    .thenComparingInt(Demand::requestId)
                    .thenComparingInt(demand -> demand.line().requestItemId());

    @Override
    public String name() {
        return "FAIR_SHARE";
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

            int[] allocated = new int[itemDemand.size()];
            int remainingStock = Math.max(0, usableStockByItem.getOrDefault(entry.getKey(), 0));

            while (remainingStock > 0) {
                int unsatisfied = 0;
                for (int i = 0; i < itemDemand.size(); i++) {
                    if (allocated[i] < itemDemand.get(i).line().quantity()) {
                        unsatisfied++;
                    }
                }
                if (unsatisfied == 0) {
                    break;
                }

                int share = remainingStock / unsatisfied;
                if (share == 0) {
                    for (int i = 0; i < itemDemand.size() && remainingStock > 0; i++) {
                        if (allocated[i] < itemDemand.get(i).line().quantity()) {
                            allocated[i]++;
                            remainingStock--;
                        }
                    }
                    break;
                }

                for (int i = 0; i < itemDemand.size(); i++) {
                    int remainingNeed = itemDemand.get(i).line().quantity() - allocated[i];
                    if (remainingNeed > 0) {
                        int grant = Math.min(remainingNeed, share);
                        allocated[i] += grant;
                        remainingStock -= grant;
                    }
                }
            }

            // Keep request-age insertion order visible to AllocationPlanner.
            for (int i = 0; i < itemDemand.size(); i++) {
                selected.put(itemDemand.get(i).line().requestItemId(), allocated[i]);
            }
        }

        return Collections.unmodifiableMap(selected);
    }

    private record Demand(int requestId, String createdAt, RequestLine line) {
    }
}
