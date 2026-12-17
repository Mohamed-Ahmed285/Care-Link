package com.example.carelink.model;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** State representing a failed or cancelled delivery attempt that may be retried or cancelled. */
public final class FailedState implements DeliveryState {

    public static final FailedState INSTANCE = new FailedState();

    private static final Set<DeliveryAction> ALLOWED = Collections.unmodifiableSet(
            EnumSet.of(DeliveryAction.RETRY, DeliveryAction.CANCEL));

    private FailedState() {
    }

    @Override
    public String code() {
        return "FAILED";
    }

    @Override
    public Set<DeliveryAction> allowedActions() {
        return ALLOWED;
    }

    @Override
    public void pickUp(Delivery delivery) {
        throw new IllegalStateException("Retry the failed delivery before picking it up again.");
    }

    @Override
    public void fail(Delivery delivery, String reason) {
        throw new IllegalStateException("Delivery is already marked as failed.");
    }

    @Override
    public void retry(Delivery delivery) {
        delivery.recordRetried(ScheduledState.INSTANCE);
    }

    @Override
    public void handOff(Delivery delivery) {
        throw new IllegalStateException("Cannot confirm handoff for a failed delivery; retry it first.");
    }

    @Override
    public void cancel(Delivery delivery, String reason) {
        String effectiveReason;
        if (reason != null && !reason.isBlank()) {
            effectiveReason = reason.trim();
        } else {
            String existing = delivery.getFailureReason();
            effectiveReason = (existing != null && !existing.isBlank()) ? existing : "Cancelled";
        }
        delivery.recordCancelled(FailedState.INSTANCE, effectiveReason);
    }

    @Override
    public String toString() {
        return code();
    }
}
