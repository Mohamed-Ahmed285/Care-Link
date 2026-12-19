package com.example.carelink.service;

import com.example.carelink.model.ReliefEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class RequestStatusView implements ReliefEventListener {
    private final Map<Integer, String> statuses = Collections.synchronizedMap(new LinkedHashMap<>());

    public void updateStatus(int requestId, String status) {
        statuses.put(requestId, status);
    }

    public String getStatus(int requestId) {
        return statuses.get(requestId);
    }

    public List<String> getStatuses() {
        synchronized (statuses) {
            return new ArrayList<>(statuses.values());
        }
    }

    @Override
    public void onReliefEvent(ReliefEvent event) {
        if ("DELIVERY".equals(event.aggregateType())) {
            updateStatus(event.aggregateId(), event.eventType());
        }
    }
}
