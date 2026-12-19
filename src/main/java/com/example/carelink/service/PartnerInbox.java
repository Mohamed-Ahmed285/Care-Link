package com.example.carelink.service;

import com.example.carelink.dao.DispatchDAO;
import com.example.carelink.model.Notification;
import com.example.carelink.model.ReliefEvent;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Concrete GoF Observer reacting to committed request and delivery status events
 * by persisting partner notifications to SQLite.
 */
public class PartnerInbox implements ReliefEventListener {
    private final DispatchDAO dispatchDAO;
    private final Integer scopedPartnerId;

    /** Observes events for all partners by resolving each event's partner_id. */
    public PartnerInbox(DispatchDAO dispatchDAO) {
        this(dispatchDAO, null);
    }

    /** Optional partner-scoped constructor for targeted tests/views. */
    public PartnerInbox(DispatchDAO dispatchDAO, Integer partnerId) {
        this.dispatchDAO = dispatchDAO;
        this.scopedPartnerId = partnerId;
    }

    @Override
    public void onReliefEvent(ReliefEvent event) {
        if (event == null || event.eventType() == null || event.aggregateType() == null) {
            return;
        }
        String notificationType = resolveNotificationType(event.eventType());
        if (notificationType == null) {
            return;
        }

        try {
            Integer targetPartnerId = resolvePartnerId(event);
            if (targetPartnerId == null) {
                return; // Direct request without a partner; skip per notifications CHECK constraint.
            }
            if (scopedPartnerId != null && !scopedPartnerId.equals(targetPartnerId)) {
                return;
            }
            String message = formatMessage(event);
            dispatchDAO.insertNotification(null, targetPartnerId, notificationType, message);
        } catch (SQLException ignored) {
        }
    }

    public List<Notification> getNotifications() throws SQLException {
        if (scopedPartnerId == null) {
            return List.of();
        }
        return dispatchDAO.listPartnerNotifications(scopedPartnerId);
    }

    public List<Notification> getNotifications(int partnerId) throws SQLException {
        return dispatchDAO.listPartnerNotifications(partnerId);
    }

    public List<DispatchDAO.PartnerNotificationRow> getPartnerNotificationRows(Integer filterPartnerId)
            throws SQLException {
        Integer effectiveFilter = filterPartnerId != null ? filterPartnerId : scopedPartnerId;
        return dispatchDAO.listAllPartnerNotifications(effectiveFilter);
    }

    private Integer resolvePartnerId(ReliefEvent event) throws SQLException {
        if ("DELIVERY".equals(event.aggregateType())) {
            Optional<DispatchDAO.DeliveryContext> ctx = dispatchDAO.findDeliveryContext(event.aggregateId());
            if (ctx.isPresent()) {
                return ctx.get().partnerId();
            }
            return scopedPartnerId;
        }
        if ("REQUEST".equals(event.aggregateType())) {
            return dispatchDAO.findPartnerIdByRequestId(event.aggregateId()).orElse(scopedPartnerId);
        }
        return null;
    }

    private static String resolveNotificationType(String eventType) {
        if (eventType.startsWith("REQUEST_")) {
            return "REQUEST_UPDATE";
        }
        if (eventType.contains("HANDOFF")) {
            return "HANDOFF_UPDATE";
        }
        if (eventType.startsWith("DISPATCH_") || eventType.startsWith("DELIVERY_")) {
            return "DISPATCH_UPDATE";
        }
        return null;
    }

    private static String formatMessage(ReliefEvent event) {
        String prefix = "DELIVERY".equals(event.aggregateType())
                ? "Delivery #" + event.aggregateId()
                : "Request #" + event.aggregateId();
        String payload = event.eventPayload();
        if (payload == null || payload.isBlank()) {
            return prefix + ": " + event.eventType();
        }
        return prefix + " [" + event.eventType() + "] - " + payload;
    }
}
