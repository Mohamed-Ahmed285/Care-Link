package com.example.carelink.model;

public class PartnerIntakeRecord {

    private final String sourceName;
    private final String externalId;
    private final String partnerName;
    private final String partnerType;
    private final String requesterName;
    private final String requesterPhone;
    private final String requestType;
    private final int urgency;
    private final String address;
    private final String details;
    private final String itemName;
    private final int quantity;
    private final String unit;
    private final boolean refrigerated;

    public PartnerIntakeRecord(String sourceName, String externalId, String partnerName, String partnerType,
            String requesterName, String requesterPhone, String requestType, int urgency, String address,
            String details, String itemName, int quantity, String unit, boolean refrigerated) {
        this.sourceName = sourceName;
        this.externalId = externalId;
        this.partnerName = partnerName;
        this.partnerType = partnerType;
        this.requesterName = requesterName;
        this.requesterPhone = requesterPhone;
        this.requestType = requestType;
        this.urgency = urgency;
        this.address = address;
        this.details = details;
        this.itemName = itemName;
        this.quantity = quantity;
        this.unit = unit;
        this.refrigerated = refrigerated;
    }

    public String getSourceName() { return sourceName; }
    public String getExternalId() { return externalId; }
    public String getPartnerName() { return partnerName; }
    public String getPartnerType() { return partnerType; }
    public String getRequesterName() { return requesterName; }
    public String getRequesterPhone() { return requesterPhone; }
    public String getRequestType() { return requestType; }
    public int getUrgency() { return urgency; }
    public String getAddress() { return address; }
    public String getDetails() { return details; }
    public String getItemName() { return itemName; }
    public int getQuantity() { return quantity; }
    public String getUnit() { return unit; }
    /** True when the requested food must be kept cold (used by ColdStorageCheck). */
    public boolean isRefrigerated() { return refrigerated; }
}
