package com.example.carelink.service;

import com.example.carelink.model.ReliefEvent;
import com.example.carelink.model.ShortageAlert;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class ShortageAlertPanel implements ReliefEventListener {
    private final List<ReliefEvent> shortages = new CopyOnWriteArrayList<>();

    @Override
    public void onReliefEvent(ReliefEvent event) {
        if ("SHORTAGE_DETECTED".equals(event.eventType())) {
            shortages.add(0, event);
        }
    }

    public void onShortage(ShortageAlert alert) {
        shortages.add(0, new ReliefEvent(alert.alertId(), "SHORTAGE_DETECTED",
                "SHORTAGE_ALERT", alert.alertId(), "Shortage of " + alert.shortageQuantity(),
                alert.createdAt()));
    }

    public List<ReliefEvent> getShortages() {
        return List.copyOf(shortages);
    }

    public int getCount() {
        return shortages.size();
    }
}
