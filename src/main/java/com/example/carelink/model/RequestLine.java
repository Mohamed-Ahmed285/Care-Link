package com.example.carelink.model;

public record RequestLine(int requestItemId, int requestId, int itemId, String itemName, int quantity) {
}
