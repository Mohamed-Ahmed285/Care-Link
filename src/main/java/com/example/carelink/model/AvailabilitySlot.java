package com.example.carelink.model;

public class AvailabilitySlot {

    private int availabilityId;
    private int volunteerId;
    private String startTime;
    private String endTime;
    private AvailabilityStatus status;

    // Creating a new availability slot
    public AvailabilitySlot(int volunteerId, String startTime, String endTime, AvailabilityStatus status) {
        this.volunteerId = volunteerId;
        this.startTime = startTime;
        this.endTime = endTime;
        this.status = status;
    }

    // Retrieving an availability slot from the database
    public AvailabilitySlot(int availabilityId, int volunteerId, String startTime, String endTime, AvailabilityStatus status) {
        this.availabilityId = availabilityId;
        this.volunteerId = volunteerId;
        this.startTime = startTime;
        this.endTime = endTime;
        this.status = status;
    }

    public int getAvailabilityId() {
        return availabilityId;
    }

    public int getVolunteerId() {
        return volunteerId;
    }

    public String getStartTime() {
        return startTime;
    }

    public String getEndTime() {
        return endTime;
    }

    public AvailabilityStatus getStatus() {
        return status;
    }

    public void setAvailabilityId(int availabilityId) {
        this.availabilityId = availabilityId;
    }
}
