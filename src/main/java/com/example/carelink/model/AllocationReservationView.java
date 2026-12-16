package com.example.carelink.model;

/** Read model showing a persisted allocation's reserved quantity, stock lot, and delivery state. */
public record AllocationReservationView(
        int allocationId,
        int planId,
        int requestId,
        String requesterName,
        int urgency,
        String policyName,
        String itemName,
        int requestedQuantity,
        int allocatedQuantity,
        int lotId,
        String expiryDate,
        String reservationStatus,
        String deliveryState,
        String reservedAt
) {
}
