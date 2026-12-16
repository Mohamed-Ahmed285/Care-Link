package com.example.carelink.service;

import com.example.carelink.dao.StockLotDAO;
import com.example.carelink.model.AllocationPlan;
import com.example.carelink.model.RequestLine;
import com.example.carelink.model.StockLot;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AllocationPlanner {
    private final StockLotDAO stock;

    public AllocationPlanner(StockLotDAO stock) {
        this.stock = stock;
    }

    public AllocationPlan plan(List<RequestLine> demand, Map<Integer, Integer> quantities) throws SQLException {
        // Give the builder every request line so it can report demand the policy skipped.
        AllocationPlanBuilder builder = new AllocationPlanBuilder(demand);
        Map<Integer, RequestLine> byId = new HashMap<>();
        for (RequestLine line : demand) {
            byId.put(line.requestItemId(), line);
        }
        Map<Integer, List<StockLot>> lotsByItem = new HashMap<>();
        Map<Integer, Integer> remainingByLot = new HashMap<>();
        String today = LocalDate.now().toString();

        // The policy's map order determines which request gets first access to shared stock.
        for (var selection : quantities.entrySet()) {
            RequestLine line = byId.get(selection.getKey());
            int remaining = selection.getValue();
            if (line == null || remaining < 0 || remaining > line.quantity()) {
                throw new IllegalArgumentException("Policy quantities must be within the selected request item's demand.");
            }
            if (remaining == 0) {
                continue;
            }
            List<StockLot> lots = lotsByItem.get(line.itemId());
            if (lots == null) {
                // The DAO returns usable lots in earliest-expiry order.
                lots = stock.getUsableLotsByItem(line.itemId(), today);
                lotsByItem.put(line.itemId(), lots);
            }
            for (StockLot lot : lots) {
                int available = remainingByLot.getOrDefault(lot.getLotId(), lot.getUsableQuantity());
                int quantity = Math.min(remaining, available);
                if (quantity > 0) {
                    builder.addLine(line.requestItemId(), lot, quantity);
                    // Track stock used by the preview so a later request can't reuse it.
                    remainingByLot.put(lot.getLotId(), available - quantity);
                    remaining -= quantity;
                }
                if (remaining == 0) {
                    break;
                }
            }
        }
        return builder.build();
    }
}
