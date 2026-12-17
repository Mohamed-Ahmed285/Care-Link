package com.example.carelink.model;

import java.util.Set;

/** Terminal state after a delivery has been handed off to the recipient. */
public final class HandedOffState implements DeliveryState {

    public static final HandedOffState INSTANCE = new HandedOffState();

    private HandedOffState() {
    }

    @Override
    public String code() {
        return "HANDED_OFF";
    }

    @Override
    public Set<DeliveryAction> allowedActions() {
        return Set.of();
    }

    @Override
    public void pickUp(Delivery delivery) {
        throw new IllegalStateException("Delivery has already been handed off.");
    }

    @Override
    public void fail(Delivery delivery, String reason) {
        throw new IllegalStateException("Delivery has already been handed off.");
    }

    @Override
    public void retry(Delivery delivery) {
        throw new IllegalStateException("Delivery has already been handed off.");
    }

    @Override
    public void handOff(Delivery delivery) {
        throw new IllegalStateException("Delivery has already been handed off.");
    }

    @Override
    public void cancel(Delivery delivery, String reason) {
        throw new IllegalStateException("Cannot cancel a delivery that has already been handed off.");
    }

    @Override
    public String toString() {
        return code();
    }
}
