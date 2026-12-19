package com.example.carelink.service;

import com.example.carelink.dao.DispatchDAO;
import com.example.carelink.model.Notification;
import com.example.carelink.model.ReliefEvent;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class PartnerInbox implements ReliefEventListener {
    private final DispatchDAO dispatchDAO;
    private final Integer partnerId;
    private final List<Notification> notifications = new ArrayList<>();

    public PartnerInbox(DispatchDAO dispatchDAO, Integer partnerId) {
        this.dispatchDAO = dispatchDAO;
        this.partnerId = partnerId;
    }

    @Override
    public void onReliefEvent(ReliefEvent event) {
        if (partnerId == null) return;
        if (!event.eventType().contains("HANDOFF") && !event.eventType().contains("DISPATCH")) return;
        try {
            dispatchDAO.insertNotification(null, partnerId,
                    "HANDOFF_UPDATE", event.eventPayload());
        } catch (SQLException ignored) {
        }
    }

    public List<Notification> getNotifications() throws SQLException {
        if (partnerId == null) return List.of();
        notifications.clear();
        notifications.addAll(dispatchDAO.listPartnerNotifications(partnerId));
        return List.copyOf(notifications);
    }
}
