package com.example.carelink.model;

import java.util.List;

public record AssistanceRequest(int id, String requester, String phone, String address,
                                Integer partnerId, String partnerName, RequestType type, int urgency,
                                boolean refrigerated, String details, Status status, String rejectionReason,
                                String createdAt, List<RequestLine> lines) {
    public enum Status {
        PENDING, UNDER_REVIEW, APPROVED, REJECTED, PARTIALLY_FULFILLED, FULFILLED, CANCELLED;

        public boolean canReview() {
            return this == PENDING || this == UNDER_REVIEW || this == REJECTED;
        }
    }

    public AssistanceRequest {
        lines = List.copyOf(lines);
    }
}
