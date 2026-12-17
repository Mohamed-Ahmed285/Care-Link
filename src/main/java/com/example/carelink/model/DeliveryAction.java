package com.example.carelink.model;

/** Lifecycle actions that can be attempted on a {@link Delivery}. */
public enum DeliveryAction {
    PICK_UP,
    FAIL,
    RETRY,
    HAND_OFF,
    CANCEL
}
