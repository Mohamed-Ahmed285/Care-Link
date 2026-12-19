package com.example.carelink.model;

public record VolunteerAssignment(
        int assignmentId,
        int deliveryId,
        int volunteerId,
        String assignedAt,
        String status,
        String notes) {
}
