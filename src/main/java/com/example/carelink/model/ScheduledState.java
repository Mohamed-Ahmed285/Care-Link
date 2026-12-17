package com.example.carelink.model;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** Initial scheduled state before a volunteer picks up the allocation. */
public final class ScheduledState implements DeliveryState {

    public static final ScheduledState INSTANCE = new ScheduledState();

    private static final Set<DeliveryAction> ALLOWED = Collections.unmodifiableSet(
            EnumSet.of(DeliveryAction.PICK_UP, DeliveryAction.FAIL, DeliveryAction.CANCEL));

    private ScheduledState() {
    }

    @Override
    public String code() {
        return "SCHEDULED";
    }

    @Override
    public Set<DeliveryAction> allowedActions() {
        return ALLOWED;
    }

    @Override
    public void pickUp(Delivery delivery) {
        delivery.recordPickedUp(PickedUpState.INSTANCE);
    }

    @Override
    public void fail(Delivery delivery, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Failure reason is required.");
        }
        delivery.recordFailed(FailedState.INSTANCE, reason.trim());
    }

    @Override
    public void retry(Delivery delivery) {
        throw new IllegalStateException("Only a failed delivery can be retried.");
    }

    @Override
    public void handOff(Delivery delivery) {
        throw new IllegalStateException("Delivery must be picked up before handoff can be confirmed.");
    }

    @Override
    public void cancel(Delivery delivery, String reason) {
        String normalizedReason = (reason == null || reason.isBlank()) ? "Cancelled" : reason.trim();
        delivery.recordCancelled(FailedState.INSTANCE, normalizedReason);
    }

    @Override
    public String toString() {
        return code();
    }
}
