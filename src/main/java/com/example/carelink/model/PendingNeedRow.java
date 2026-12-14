package com.example.carelink.model;

/**
 * Row describing an open or partially fulfilled assistance request and any open shortage.
 */
public record PendingNeedRow(
        int requestId,
        String requesterName,
        String partnerName,
        String requestType,
        int urgency,
        String requestStatus,
        String itemName,
        int requestedQuantity,
        int openShortageQuantity,
        String createdAt) {
}
