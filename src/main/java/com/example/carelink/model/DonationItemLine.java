package com.example.carelink.model;

/**
 * One supply-item line inside a multi-item donation delivery or pledge.
 */
public record DonationItemLine(int itemId, int quantity, String expiryDate) {
}
