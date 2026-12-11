package com.example.carelink.model;

public class PartnerOrganization {

    private int partnerId;
    private String partnerName;
    private String partnerType;
    private String address;
    private String contactName;
    private String contactEmail;
    private String contactPhone;
    private boolean active;
    private boolean hasColdStorage;
    private boolean shelterProgramApproved;
    private String createdAt;

    // Constructor for a new partner
    public PartnerOrganization(String partnerName, String partnerType, String address, String contactName,
            String contactEmail, String contactPhone) {
        this.partnerName = partnerName;
        this.partnerType = partnerType;
        this.address = address;
        this.contactName = contactName;
        this.contactEmail = contactEmail;
        this.contactPhone = contactPhone;
        this.active = true;
    }

    // Constructor for a partner retrieved from the database
    public PartnerOrganization(int partnerId, String partnerName, String partnerType, String address,
            String contactName, String contactEmail, String contactPhone, boolean active, String createdAt) {
        this.partnerId = partnerId;
        this.partnerName = partnerName;
        this.partnerType = partnerType;
        this.address = address;
        this.contactName = contactName;
        this.contactEmail = contactEmail;
        this.contactPhone = contactPhone;
        this.active = active;
        this.createdAt = createdAt;
    }

    public int getPartnerId() {
        return partnerId;
    }

    public String getPartnerName() {
        return partnerName;
    }

    public String getPartnerType() {
        return partnerType;
    }

    public String getAddress() {
        return address;
    }

    public String getContactName() {
        return contactName;
    }

    public String getContactEmail() {
        return contactEmail;
    }

    public String getContactPhone() {
        return contactPhone;
    }

    public boolean isActive() {
        return active;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setPartnerId(int partnerId) {
        this.partnerId = partnerId;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public boolean hasColdStorage() {
        return hasColdStorage;
    }

    public boolean isShelterProgramApproved() {
        return shelterProgramApproved;
    }

    public void setHasColdStorage(boolean hasColdStorage) {
        this.hasColdStorage = hasColdStorage;
    }

    public void setShelterProgramApproved(boolean shelterProgramApproved) {
        this.shelterProgramApproved = shelterProgramApproved;
    }

    public void setPartnerName(String partnerName) {
        this.partnerName = partnerName;
    }

    public void setPartnerType(String partnerType) {
        this.partnerType = partnerType;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public void setContactName(String contactName) {
        this.contactName = contactName;
    }

    public void setContactEmail(String contactEmail) {
        this.contactEmail = contactEmail;
    }

    public void setContactPhone(String contactPhone) {
        this.contactPhone = contactPhone;
    }
}
