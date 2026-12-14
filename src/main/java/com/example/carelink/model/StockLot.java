package com.example.carelink.model;

import java.time.LocalDate;

/**
 * Represents a batch of a single SupplyItem with its own expiry date and active reservation count.
 */
public class StockLot {

    private int lotId;
    private int itemId;
    private Integer donationId;
    private int quantityReceived;
    private int quantityOnHand;
    private int reservedQuantity;
    private String expiryDate;
    private String receivedAt;
    private LotStatus status;

    private String itemName;
    private String itemCategory;
    private String itemUnit;
    private String sourceName;

    public StockLot(int itemId, Integer donationId, int quantityReceived, int quantityOnHand,
                    String expiryDate, LotStatus status) {
        this(0, itemId, donationId, quantityReceived, quantityOnHand, 0, expiryDate, null, status);
    }

    public StockLot(int lotId, int itemId, Integer donationId, int quantityReceived, int quantityOnHand,
                    int reservedQuantity, String expiryDate, String receivedAt, LotStatus status) {
        this.lotId = lotId;
        this.itemId = itemId;
        this.donationId = donationId;
        this.quantityReceived = quantityReceived;
        this.quantityOnHand = quantityOnHand;
        this.reservedQuantity = reservedQuantity;
        this.expiryDate = expiryDate;
        this.receivedAt = receivedAt;
        this.status = status;
    }

    public int getLotId() {
        return lotId;
    }

    public void setLotId(int lotId) {
        this.lotId = lotId;
    }

    public int getItemId() {
        return itemId;
    }

    public Integer getDonationId() {
        return donationId;
    }

    public int getQuantityReceived() {
        return quantityReceived;
    }

    public int getQuantityOnHand() {
        return quantityOnHand;
    }

    public int getReservedQuantity() {
        return reservedQuantity;
    }

    public String getExpiryDate() {
        return expiryDate;
    }

    public String getReceivedAt() {
        return receivedAt;
    }

    public LotStatus getStatus() {
        return status;
    }

    public String getItemName() {
        return itemName;
    }

    public String getItemCategory() {
        return itemCategory;
    }

    public String getItemUnit() {
        return itemUnit;
    }

    public void setItemDetails(String itemName, String itemCategory, String itemUnit) {
        this.itemName = itemName;
        this.itemCategory = itemCategory;
        this.itemUnit = itemUnit;
    }

    public String getSourceName() {
        return sourceName;
    }

    public void setSourceName(String sourceName) {
        this.sourceName = sourceName;
    }

    /**
     * Quantity available for new allocations ({@code onHand - activeReserved}),
     * or 0 if the lot is not AVAILABLE or has passed its expiry date.
     */
    public int getUsableQuantity() {
        if (status != LotStatus.AVAILABLE || isExpiredOn(LocalDate.now())) {
            return 0;
        }
        return Math.max(0, quantityOnHand - reservedQuantity);
    }

    public boolean isExpiredOn(LocalDate date) {
        if (expiryDate == null || expiryDate.isBlank()) {
            return false;
        }
        return LocalDate.parse(expiryDate).isBefore(date);
    }
}
