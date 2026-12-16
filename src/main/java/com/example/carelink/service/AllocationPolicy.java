package com.example.carelink.service;

import com.example.carelink.model.AssistanceRequest;

import java.util.List;
import java.util.Map;

public interface AllocationPolicy {

    /**
     * Stable policy identifier. These names match the database policy_name values.
     */
    String name();

    /**
     * Selects a quantity for each saved request item. Implementations must preserve
     * their priority order in the returned map because the planner uses that order
     * when assigning requests to shared stock lots.
     */
    Map<Integer, Integer> selectQuantities(
            List<AssistanceRequest> requests,
            Map<Integer, Integer> usableStockByItem);
}
