package com.example.carelink;

import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.RequestLine;
import com.example.carelink.model.RequestType;
import com.example.carelink.service.FairShareAllocation;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FairShareAllocationTest {

    private final FairShareAllocation policy = new FairShareAllocation();

    @Test
    void policyNameMatchesDatabaseConstraint() {
        assertEquals("FAIR_SHARE", policy.name());
    }

    @Test
    void splitsEquallyOrderedByRequestAgeIgnoringHigherUrgency() {
        AssistanceRequest older = request(1, 2, "2026-12-01 09:00:00",
                new RequestLine(101, 1, 10, "Baby Formula", 10));
        AssistanceRequest newerUrgent = request(2, 5, "2026-12-02 09:00:00",
                new RequestLine(102, 2, 10, "Baby Formula", 10));

        // Pass newer first to confirm FairShareAllocation sorts by request age.
        Map<Integer, Integer> result = policy.selectQuantities(
                List.of(newerUrgent, older),
                Map.of(10, 12));

        assertEquals(Map.of(101, 6, 102, 6), result);
        assertEquals(List.of(101, 102), new ArrayList<>(result.keySet()));
        assertThrows(UnsupportedOperationException.class, () -> result.put(999, 1));
    }

    @Test
    void redistributesSurplusFromSmallerRequestWithoutWastingUnits() {
        AssistanceRequest small = request(1, 2, "2026-12-01 08:00:00",
                new RequestLine(201, 1, 20, "Rice", 2));
        AssistanceRequest largeA = request(2, 3, "2026-12-01 09:00:00",
                new RequestLine(202, 2, 20, "Rice", 10));
        AssistanceRequest largeB = request(3, 5, "2026-12-01 10:00:00",
                new RequestLine(203, 3, 20, "Rice", 10));

        Map<Integer, Integer> result = policy.selectQuantities(
                List.of(small, largeA, largeB),
                Map.of(20, 12));

        assertEquals(Map.of(201, 2, 202, 5, 203, 5), result);
        assertEquals(List.of(201, 202, 203), new ArrayList<>(result.keySet()));
    }

    @Test
    void assignsIndivisibleRemainderToOldestUnsatisfiedRequests() {
        AssistanceRequest older = request(1, 1, "2026-12-01 08:00:00",
                new RequestLine(301, 1, 30, "Blankets", 10));
        AssistanceRequest middle = request(2, 5, "2026-12-02 08:00:00",
                new RequestLine(302, 2, 30, "Blankets", 10));
        AssistanceRequest newest = request(3, 5, "2026-12-03 08:00:00",
                new RequestLine(303, 3, 30, "Blankets", 10));

        Map<Integer, Integer> result = policy.selectQuantities(
                List.of(newest, older, middle),
                Map.of(30, 11));

        // 11 / 3 = 3 each (9), remainder 2 goes to older and middle -> [4, 4, 3].
        assertEquals(Map.of(301, 4, 302, 4, 303, 3), result);
        assertEquals(List.of(301, 302, 303), new ArrayList<>(result.keySet()));
    }

    @Test
    void handlesSufficientAndZeroStock() {
        AssistanceRequest r1 = request(1, 3, "2026-12-01 08:00:00",
                new RequestLine(401, 1, 40, "Milk", 6),
                new RequestLine(402, 1, 41, "Soap", 5));
        AssistanceRequest r2 = request(2, 3, "2026-12-01 09:00:00",
                new RequestLine(403, 2, 40, "Milk", 4),
                new RequestLine(404, 2, 41, "Soap", 5));

        Map<Integer, Integer> result = policy.selectQuantities(
                List.of(r1, r2),
                Map.of(40, 25, 41, 0));

        assertEquals(Map.of(401, 6, 403, 4, 402, 0, 404, 0), result);
    }

    private static AssistanceRequest request(int id, int urgency, String createdAt, RequestLine... lines) {
        return new AssistanceRequest(
                id, "Requester " + id, "01012345678", "Cairo",
                null, null, RequestType.FOOD, urgency, false,
                "Details", AssistanceRequest.Status.APPROVED, null,
                createdAt, List.of(lines));
    }
}
