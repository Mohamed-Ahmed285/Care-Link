package com.example.carelink.model;

/**
 * Pairs a child KitComponent (SupplyItem or sub-AidKit) with its quantity inside a parent AidKit.
 */
public record KitComponentEntry(int componentId, KitComponent component, int quantity) {
}
