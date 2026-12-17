package com.example.carelink;

import com.example.carelink.model.Delivery;
import com.example.carelink.model.DeliveryAction;
import com.example.carelink.model.DeliveryState;
import com.example.carelink.model.FailedState;
import com.example.carelink.model.HandedOffState;
import com.example.carelink.model.PickedUpState;
import com.example.carelink.model.ScheduledState;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeliveryStateTest {

    @Test
    void demoFailRetryPickupHandoffAndBlockSecondConfirmation() {
        Delivery delivery = new Delivery(101);
        assertEquals("SCHEDULED", delivery.getStateCode());
        assertFalse(delivery.hasBeenPickedUp());

        delivery.pickUp();
        assertEquals("PICKED_UP", delivery.getStateCode());
        assertTrue(delivery.hasBeenPickedUp());
        String firstPickupTimestamp = delivery.getPickedUpAt();
        assertNotNull(firstPickupTimestamp);

        delivery.fail("  Recipient unavailable  ");
        assertEquals("FAILED", delivery.getStateCode());
        assertEquals("Recipient unavailable", delivery.getFailureReason());
        assertTrue(delivery.hasBeenPickedUp());

        delivery.retry();
        assertEquals("SCHEDULED", delivery.getStateCode());
        assertNull(delivery.getFailureReason());
        assertEquals(firstPickupTimestamp, delivery.getPickedUpAt());

        delivery.pickUp();
        assertEquals("PICKED_UP", delivery.getStateCode());
        assertEquals(firstPickupTimestamp, delivery.getPickedUpAt());

        delivery.handOff();
        assertEquals("HANDED_OFF", delivery.getStateCode());
        assertNotNull(delivery.getHandedOffAt());
        assertTrue(delivery.allowedActions().isEmpty());

        IllegalStateException secondHandoff = assertThrows(IllegalStateException.class, delivery::handOff);
        assertTrue(secondHandoff.getMessage().contains("already been handed off"));
    }

    @Test
    void prePickupFailRetryThenCompleteLifecycle() {
        Delivery delivery = new Delivery(102);

        delivery.fail("Vehicle delayed");
        assertEquals("FAILED", delivery.getStateCode());
        assertFalse(delivery.hasBeenPickedUp());
        assertEquals("Vehicle delayed", delivery.getFailureReason());

        delivery.retry();
        assertEquals("SCHEDULED", delivery.getStateCode());
        assertFalse(delivery.hasBeenPickedUp());
        assertNull(delivery.getFailureReason());

        delivery.pickUp();
        assertEquals("PICKED_UP", delivery.getStateCode());
        assertTrue(delivery.hasBeenPickedUp());

        delivery.handOff();
        assertEquals("HANDED_OFF", delivery.getStateCode());
    }

    @Test
    void scheduledStateRejectsInvalidTransitionsAndAllowsCancel() {
        Delivery delivery = new Delivery(103);

        assertEquals(Set.of(DeliveryAction.PICK_UP, DeliveryAction.FAIL, DeliveryAction.CANCEL),
                delivery.allowedActions());
        assertTrue(delivery.canPerform(DeliveryAction.PICK_UP));
        assertFalse(delivery.canPerform(DeliveryAction.RETRY));

        assertThrows(IllegalStateException.class, delivery::retry);
        assertThrows(IllegalStateException.class, delivery::handOff);
        assertThrows(IllegalArgumentException.class, () -> delivery.fail("  "));

        delivery.cancel("  Partner postponed  ");
        assertEquals("FAILED", delivery.getStateCode());
        assertEquals("Partner postponed", delivery.getFailureReason());
    }

    @Test
    void pickedUpStateRejectsPickupRetryAndCancel() {
        Delivery delivery = Delivery.fromCode(5, 104, "PICKED_UP");

        assertEquals(Set.of(DeliveryAction.HAND_OFF, DeliveryAction.FAIL), delivery.allowedActions());
        assertThrows(IllegalStateException.class, delivery::pickUp);
        assertThrows(IllegalStateException.class, delivery::retry);
        assertThrows(IllegalStateException.class, delivery::cancel);
        assertThrows(IllegalStateException.class, () -> delivery.cancel("Too late"));
        assertThrows(IllegalArgumentException.class, () -> delivery.fail(null));
    }

    @Test
    void failedStateRejectsPickupFailAndHandoffAndAllowsCancel() {
        Delivery delivery = new Delivery(105);
        delivery.fail("Road blocked");

        assertEquals(Set.of(DeliveryAction.RETRY, DeliveryAction.CANCEL), delivery.allowedActions());
        assertThrows(IllegalStateException.class, delivery::pickUp);
        assertThrows(IllegalStateException.class, () -> delivery.fail("again"));
        assertThrows(IllegalStateException.class, () -> delivery.fail(""));
        assertThrows(IllegalStateException.class, delivery::handOff);

        delivery.cancel();
        assertEquals("FAILED", delivery.getStateCode());
        assertEquals("Road blocked", delivery.getFailureReason());

        delivery.cancel("Coordinator cancelled");
        assertEquals("FAILED", delivery.getStateCode());
        assertEquals("Coordinator cancelled", delivery.getFailureReason());
    }

    @Test
    void handedOffStateBlocksAllTransitions() {
        Delivery delivery = Delivery.fromCode(9, 106, "HANDED_OFF");

        assertTrue(delivery.allowedActions().isEmpty());
        assertFalse(delivery.canPerform(DeliveryAction.HAND_OFF));
        assertFalse(delivery.canPerform(null));

        assertThrows(IllegalStateException.class, delivery::pickUp);
        assertThrows(IllegalStateException.class, () -> delivery.fail("late"));
        assertThrows(IllegalStateException.class, () -> delivery.fail(""));
        assertThrows(IllegalStateException.class, delivery::retry);
        assertThrows(IllegalStateException.class, delivery::handOff);
        assertThrows(IllegalStateException.class, delivery::cancel);
    }

    @Test
    void fromCodeResolvesAllValidStatesAndRejectsInvalidCodes() {
        assertSame(ScheduledState.INSTANCE, DeliveryState.fromCode("SCHEDULED"));
        assertSame(PickedUpState.INSTANCE, DeliveryState.fromCode(" picked_up "));
        assertSame(FailedState.INSTANCE, DeliveryState.fromCode("Failed"));
        assertSame(HandedOffState.INSTANCE, DeliveryState.fromCode("HANDED_OFF"));

        assertThrows(IllegalArgumentException.class, () -> DeliveryState.fromCode(null));
        assertThrows(IllegalArgumentException.class, () -> DeliveryState.fromCode("   "));
        assertThrows(IllegalArgumentException.class, () -> DeliveryState.fromCode("UNKNOWN"));

        Delivery hydrated = new Delivery(12, 200, "PICKED_UP",
                "2026-12-17 10:00:00", "2026-12-17 11:00:00", null, null, null);
        assertEquals(12, hydrated.getDeliveryId());
        assertEquals(200, hydrated.getAllocationId());
        assertEquals("PICKED_UP", hydrated.getStateCode());
        assertTrue(hydrated.hasBeenPickedUp());
        assertNotNull(hydrated.getLastUpdatedAt());

        assertThrows(IllegalArgumentException.class,
                () -> new Delivery(-1, 200, "SCHEDULED", null, null, null, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new Delivery(0, 0, "SCHEDULED", null, null, null, null, null));
    }
}
