package com.example.carelink.service;

import com.example.carelink.dao.StockLotDAO;
import com.example.carelink.model.Account;
import com.example.carelink.model.AllocationPlan;
import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.RequestLine;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Strategy context that turns a selected policy into a lot-level preview. */
public class AllocationService {

    private final AssistanceRequestService requests;
    private final StockLotDAO stock;
    private final AllocationPlanner planner;

    public AllocationService(AssistanceRequestService requests, StockLotDAO stock,
                             AllocationPlanner planner) {
        this.requests = requests;
        this.stock = stock;
        this.planner = planner;
    }

    public AllocationPlan preview(Account account, AllocationPolicy policy) throws SQLException {
        List<AssistanceRequest> approved = requests.getApprovedRequests(account);
        Map<Integer, Integer> usableStock = stock.getUsableStockByItem(LocalDate.now().toString());
        Map<Integer, Integer> selected = policy.selectQuantities(approved, usableStock);
        List<RequestLine> demand = approved.stream()
                .map(AssistanceRequest::lines)
                .flatMap(List::stream)
                .toList();
        return planner.plan(demand, selected);
    }
}
