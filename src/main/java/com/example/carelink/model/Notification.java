package com.example.carelink.model;

public record Notification(
        int notificationId,
        Integer recipientAccountId,
        Integer partnerId,
        String notificationType,
        String message,
        boolean read,
        String createdAt) {
}
