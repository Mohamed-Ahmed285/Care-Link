package com.example.carelink.model;

import java.util.List;

/**
 * Summary counts across all delivery states and recent dispatch audit entries.
 */
public record DeliveryOutcomeSummary(
        int totalDeliveries,
        int scheduledCount,
        int pickedUpCount,
        int failedCount,
        int handedOffCount,
        List<DispatchLogRow> recentDispatchActions) {
}
