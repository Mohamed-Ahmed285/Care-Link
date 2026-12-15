package com.example.carelink.model;

import java.util.List;

public record AllocationPlan(List<Line> lines, List<UnmetNeed> unmetNeeds) {
    public AllocationPlan {
        lines = List.copyOf(lines);
        unmetNeeds = List.copyOf(unmetNeeds);
    }

    public record Line(RequestLine requestLine, int lotId, String expiryDate, int quantity) {
    }

    public record UnmetNeed(RequestLine requestLine, int quantity) {
    }
}
