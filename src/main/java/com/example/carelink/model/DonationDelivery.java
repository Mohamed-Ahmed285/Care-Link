package com.example.carelink.model;

/**
 * Represents a donation delivery or donor pledge recorded in {@code donation_deliveries}.
 */
public class DonationDelivery {

    private int donationId;
    private Integer donorAccountId;
    private Integer partnerId;
    private Integer receivedBy;
    private String receivedAt;
    private String notes;
    private DonationStatus status;

    private String donorName;
    private String partnerName;
    private String receivedByName;
    private int lotCount;
    private int totalQuantity;

    public DonationDelivery(Integer donorAccountId, Integer partnerId, Integer receivedBy,
                            String notes, DonationStatus status) {
        this(0, donorAccountId, partnerId, receivedBy, null, notes, status);
    }

    public DonationDelivery(int donationId, Integer donorAccountId, Integer partnerId, Integer receivedBy,
                            String receivedAt, String notes, DonationStatus status) {
        this.donationId = donationId;
        this.donorAccountId = donorAccountId;
        this.partnerId = partnerId;
        this.receivedBy = receivedBy;
        this.receivedAt = receivedAt;
        this.notes = notes;
        this.status = status;
    }

    public int getDonationId() {
        return donationId;
    }

    public void setDonationId(int donationId) {
        this.donationId = donationId;
    }

    public Integer getDonorAccountId() {
        return donorAccountId;
    }

    public Integer getPartnerId() {
        return partnerId;
    }

    public Integer getReceivedBy() {
        return receivedBy;
    }

    public String getReceivedAt() {
        return receivedAt;
    }

    public String getNotes() {
        return notes;
    }

    public DonationStatus getStatus() {
        return status;
    }

    public String getDonorName() {
        return donorName;
    }

    public String getPartnerName() {
        return partnerName;
    }

    public String getReceivedByName() {
        return receivedByName;
    }

    public int getLotCount() {
        return lotCount;
    }

    public int getTotalQuantity() {
        return totalQuantity;
    }

    public void setDisplayDetails(String donorName, String partnerName, String receivedByName,
                                  int lotCount, int totalQuantity) {
        this.donorName = donorName;
        this.partnerName = partnerName;
        this.receivedByName = receivedByName;
        this.lotCount = lotCount;
        this.totalQuantity = totalQuantity;
    }

    public String getSourceDisplay() {
        if (donorName != null && !donorName.isBlank()) {
            return "Donor: " + donorName;
        }
        if (partnerName != null && !partnerName.isBlank()) {
            return "Partner: " + partnerName;
        }
        return donorAccountId != null ? "Donor #" + donorAccountId : "Partner #" + partnerId;
    }
}
