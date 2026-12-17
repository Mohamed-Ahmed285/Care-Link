package com.example.carelink.model;

/** Snapshot of a persisted row in {@code stock_reservations}. */
public record StockReservation(
        int reservationId,
        int allocationId,
        int lotId,
        int quantity,
        String status,
        String reservedAt,
        String releasedAt
) {
    public boolean isActive() {
        return "ACTIVE".equals(status);
    }

    public boolean isConsumed() {
        return "CONSUMED".equals(status);
    }
}
