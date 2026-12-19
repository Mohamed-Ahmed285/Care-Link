package com.example.carelink.model;

public record ReliefEvent(
        int eventId,
        String eventType,
        String aggregateType,
        int aggregateId,
        String eventPayload,
        String createdAt) {
}
