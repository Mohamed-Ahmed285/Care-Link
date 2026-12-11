package com.example.carelink.service;

public record ImportOutcome(String reference, Status status, String message, Integer requestId) {

    public enum Status { IMPORTED, DUPLICATE, REJECTED }

    public boolean isImported() {
        return status == Status.IMPORTED;
    }
}
