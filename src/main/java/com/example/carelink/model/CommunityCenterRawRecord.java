package com.example.carelink.model;

public class CommunityCenterRawRecord {
    private final String caseId;
    private final String partnerName;
    private final String partnerType;
    private final String recipient;
    private final String phoneNumber;
    private final String caseCategory;
    private final String priorityLevel;
    private final String location;
    private final String requestedItem;
    private final String requestedAmount;
    private final String measure;
    private final String notes;

    public CommunityCenterRawRecord(String caseId, String partnerName, String partnerType, String recipient,
            String phoneNumber, String caseCategory, String priorityLevel, String location,
            String requestedItem, String requestedAmount, String measure, String notes) {
        this.caseId = caseId;
        this.partnerName = partnerName;
        this.partnerType = partnerType;
        this.recipient = recipient;
        this.phoneNumber = phoneNumber;
        this.caseCategory = caseCategory;
        this.priorityLevel = priorityLevel;
        this.location = location;
        this.requestedItem = requestedItem;
        this.requestedAmount = requestedAmount;
        this.measure = measure;
        this.notes = notes;
    }

    public String getCaseId() { return caseId; }
    public String getPartnerName() { return partnerName; }
    public String getPartnerType() { return partnerType; }
    public String getRecipient() { return recipient; }
    public String getPhoneNumber() { return phoneNumber; }
    public String getCaseCategory() { return caseCategory; }
    public String getPriorityLevel() { return priorityLevel; }
    public String getLocation() { return location; }
    public String getRequestedItem() { return requestedItem; }
    public String getRequestedAmount() { return requestedAmount; }
    public String getMeasure() { return measure; }
    public String getNotes() { return notes; }
}
