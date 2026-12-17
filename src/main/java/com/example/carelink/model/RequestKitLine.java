package com.example.carelink.model;

/** Represents an AidKit requested on an assistance request. */
public record RequestKitLine(
        int requestKitId,
        int requestId,
        int kitId,
        String kitName,
        int quantity
) {
}
