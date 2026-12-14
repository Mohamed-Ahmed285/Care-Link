package com.example.carelink.model;

/**
 * Aggregated inventory status row for one supply item.
 */
public record InventoryReportRow(
        int itemId,
        String itemName,
        String category,
        String unit,
        int totalOnHand,
        int totalReserved,
        int usableQuantity,
        int expiredOrDamagedQuantity,
        int expiringSoonLots) {
}
