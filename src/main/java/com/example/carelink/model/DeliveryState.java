package com.example.carelink.model;

import java.util.Locale;
import java.util.Set;

/**
 * GoF State interface for the delivery lifecycle.
 * Concrete states enforce valid transitions and persistence codes.
 */
public interface DeliveryState {

    /** SQLite {@code deliveries.current_state} code for this state. */
    String code();

    /** Unmodifiable set of actions permitted from this state. */
    Set<DeliveryAction> allowedActions();

    void pickUp(Delivery delivery);

    void fail(Delivery delivery, String reason);

    void retry(Delivery delivery);

    void handOff(Delivery delivery);

    void cancel(Delivery delivery, String reason);

    /** Resolves a persisted SQLite state code into its concrete state singleton. */
    static DeliveryState fromCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Delivery state code is required.");
        }
        return switch (code.trim().toUpperCase(Locale.ROOT)) {
            case "SCHEDULED" -> ScheduledState.INSTANCE;
            case "PICKED_UP" -> PickedUpState.INSTANCE;
            case "FAILED" -> FailedState.INSTANCE;
            case "HANDED_OFF" -> HandedOffState.INSTANCE;
            default -> throw new IllegalArgumentException("Unknown delivery state code: " + code);
        };
    }
}
