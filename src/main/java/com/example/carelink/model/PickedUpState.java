package com.example.carelink.model;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** State after stock has been picked up and is in transit to the partner/recipient. */
public final class PickedUpState implements DeliveryState {

    public static final PickedUpState INSTANCE = new PickedUpState();

    private static final Set<DeliveryAction> ALLOWED = Collections.unmodifiableSet(
            EnumSet.of(DeliveryAction.HAND_OFF, DeliveryAction.FAIL));

    private PickedUpState() {
    }

    @Override
    public String code() {
        return "PICKED_UP";
    }

    @Override
    public Set<DeliveryAction> allowedActions() {
        return ALLOWED;
    }

    @Override
    public void pickUp(Delivery delivery) {
        throw new IllegalStateException("Delivery has already been picked up.");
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
        delivery.recordHandedOff(HandedOffState.INSTANCE);
    }

    @Override
    public void cancel(Delivery delivery, String reason) {
        throw new IllegalStateException("Cannot cancel a delivery after pickup; record a failed attempt instead.");
    }

    @Override
    public String toString() {
        return code();
    }
}
