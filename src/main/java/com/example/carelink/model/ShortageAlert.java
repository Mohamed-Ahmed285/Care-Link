package com.example.carelink.model;

/** Snapshot of a persisted row in {@code shortage_alerts}. */
public record ShortageAlert(
        int alertId,
        int requestItemId,
        int availableQuantity,
        int requestedQuantity,
        int shortageQuantity,
        String alertStatus,
        Integer notificationId,
        String createdAt
) {
}
