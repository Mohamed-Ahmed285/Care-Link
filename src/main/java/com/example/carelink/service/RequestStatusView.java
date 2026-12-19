package com.example.carelink.service;

import com.example.carelink.dao.DispatchDAO;
import com.example.carelink.model.ReliefEvent;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Concrete GoF Observer tracking the live latest status of each assistance request
 * across both review decisions (REQUEST events) and delivery transitions (DELIVERY events).
 */
public class RequestStatusView implements ReliefEventListener {

    public record StatusEntry(int requestId, String status, String details, String updatedAt) {
    }

    private final DispatchDAO dispatchDAO;
    private final Map<Integer, String> statuses = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<Integer, StatusEntry> entries = Collections.synchronizedMap(new LinkedHashMap<>());

    public RequestStatusView() {
        this(null);
    }

    public RequestStatusView(DispatchDAO dispatchDAO) {
        this.dispatchDAO = dispatchDAO;
    }

    public void updateStatus(int requestId, String status) {
        updateStatus(requestId, status, "", "");
    }

    public void updateStatus(int requestId, String status, String details, String updatedAt) {
        statuses.put(requestId, status);
        entries.put(requestId, new StatusEntry(
                requestId,
                status,
                details == null ? "" : details,
                updatedAt == null ? "" : updatedAt));
    }

    public String getStatus(int requestId) {
        return statuses.get(requestId);
    }

    public List<String> getStatuses() {
        synchronized (statuses) {
            return new ArrayList<>(statuses.values());
        }
    }

    public List<StatusEntry> getEntries() {
        synchronized (entries) {
            List<StatusEntry> list = new ArrayList<>(entries.values());
            Collections.reverse(list);
            return list;
        }
    }

    @Override
    public void onReliefEvent(ReliefEvent event) {
        if (event == null || event.aggregateType() == null || event.eventType() == null) {
            return;
        }
        String details = event.eventPayload() == null ? "" : event.eventPayload();
        String updatedAt = event.createdAt() == null ? "" : event.createdAt();

        if ("REQUEST".equals(event.aggregateType())) {
            updateStatus(event.aggregateId(), event.eventType(), details, updatedAt);
        } else if ("DELIVERY".equals(event.aggregateType())) {
            Integer requestId = resolveRequestId(event.aggregateId());
            if (requestId != null) {
                String deliveryDetails = "Delivery #" + event.aggregateId()
                        + (details.isBlank() ? "" : " - " + details);
                updateStatus(requestId, event.eventType(), deliveryDetails, updatedAt);
            }
        }
    }

    private Integer resolveRequestId(int deliveryId) {
        if (dispatchDAO == null) {
            return deliveryId;
        }
        try {
            return dispatchDAO.findDeliveryContext(deliveryId)
                    .map(DispatchDAO.DeliveryContext::requestId)
                    .orElse(deliveryId);
        } catch (SQLException e) {
            return deliveryId;
        }
    }
}
