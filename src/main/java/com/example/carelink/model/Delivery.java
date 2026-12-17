package com.example.carelink.model;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Set;

/**
 * GoF State context representing the operational lifecycle of an allocated delivery.
 * Delegates lifecycle transitions to the active {@link DeliveryState}.
 */
public class Delivery {

    private static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final int deliveryId;
    private final int allocationId;
    private DeliveryState state;
    private String scheduledAt;
    private String pickedUpAt;
    private String handedOffAt;
    private String lastUpdatedAt;
    private String failureReason;

    public Delivery(int allocationId) {
        this(0, allocationId, ScheduledState.INSTANCE.code(),
                nowTimestamp(), null, null, nowTimestamp(), null);
    }

    public Delivery(int deliveryId, int allocationId, String stateCode,
                    String scheduledAt, String pickedUpAt, String handedOffAt,
                    String lastUpdatedAt, String failureReason) {
        if (deliveryId < 0) {
            throw new IllegalArgumentException("Delivery id cannot be negative.");
        }
        if (allocationId <= 0) {
            throw new IllegalArgumentException("Allocation id must be positive.");
        }
        this.deliveryId = deliveryId;
        this.allocationId = allocationId;
        this.state = DeliveryState.fromCode(stateCode);
        this.scheduledAt = scheduledAt;
        this.pickedUpAt = pickedUpAt;
        this.handedOffAt = handedOffAt;
        this.lastUpdatedAt = (lastUpdatedAt == null || lastUpdatedAt.isBlank())
                ? nowTimestamp()
                : lastUpdatedAt;
        this.failureReason = failureReason;
    }

    /** Convenience factory for reconstructing a delivery from its persisted state code. */
    public static Delivery fromCode(int deliveryId, int allocationId, String stateCode) {
        DeliveryState resolved = DeliveryState.fromCode(stateCode);
        String now = nowTimestamp();
        String pickedUp = (resolved == PickedUpState.INSTANCE || resolved == HandedOffState.INSTANCE) ? now : null;
        String handedOff = (resolved == HandedOffState.INSTANCE) ? now : null;
        return new Delivery(deliveryId, allocationId, resolved.code(), now, pickedUp, handedOff, now, null);
    }

    public void pickUp() {
        state.pickUp(this);
    }

    public void fail(String reason) {
        state.fail(this, reason);
    }

    public void retry() {
        state.retry(this);
    }

    public void handOff() {
        state.handOff(this);
    }

    public void cancel(String reason) {
        state.cancel(this, reason);
    }

    public void cancel() {
        cancel(null);
    }

    public int getDeliveryId() {
        return deliveryId;
    }

    public int getAllocationId() {
        return allocationId;
    }

    public DeliveryState getState() {
        return state;
    }

    public String getStateCode() {
        return state.code();
    }

    public Set<DeliveryAction> allowedActions() {
        return state.allowedActions();
    }

    public boolean canPerform(DeliveryAction action) {
        return action != null && state.allowedActions().contains(action);
    }

    public boolean hasBeenPickedUp() {
        return pickedUpAt != null;
    }

    public String getScheduledAt() {
        return scheduledAt;
    }

    public String getPickedUpAt() {
        return pickedUpAt;
    }

    public String getHandedOffAt() {
        return handedOffAt;
    }

    public String getLastUpdatedAt() {
        return lastUpdatedAt;
    }

    public String getFailureReason() {
        return failureReason;
    }

    void recordPickedUp(DeliveryState nextState) {
        String now = nowTimestamp();
        this.state = nextState;
        // Preserve the original pickup timestamp across a post-pickup failure/retry so stock is consumed once.
        if (this.pickedUpAt == null) {
            this.pickedUpAt = now;
        }
        this.failureReason = null;
        this.lastUpdatedAt = now;
    }

    void recordFailed(DeliveryState nextState, String reason) {
        this.state = nextState;
        this.failureReason = reason;
        this.lastUpdatedAt = nowTimestamp();
    }

    void recordRetried(DeliveryState nextState) {
        String now = nowTimestamp();
        this.state = nextState;
        this.failureReason = null;
        this.scheduledAt = now;
        this.lastUpdatedAt = now;
    }

    void recordHandedOff(DeliveryState nextState) {
        String now = nowTimestamp();
        this.state = nextState;
        this.handedOffAt = now;
        this.failureReason = null;
        this.lastUpdatedAt = now;
    }

    void recordCancelled(DeliveryState nextState, String reason) {
        this.state = nextState;
        this.failureReason = reason;
        this.lastUpdatedAt = nowTimestamp();
    }

    private static String nowTimestamp() {
        return LocalDateTime.now().format(TIMESTAMP_FORMAT);
    }
}
