package com.example.carelink.model;

/**
 * Audit entry from {@code dispatch_history} displayed in the Delivery Outcomes report.
 */
public record DispatchLogRow(
        int dispatchActionId,
        int deliveryId,
        String commandName,
        String executedByName,
        String result,
        String details,
        String executedAt) {
}
