package com.example.carelink.service;

import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.PartnerOrganization;
import com.example.carelink.model.RequestType;

import java.util.ArrayList;
import java.util.List;

abstract class VerificationHandler {
    record Result(String checkName, String reason) {
        boolean passed() {
            return reason == null;
        }
    }

    private VerificationHandler next;

    VerificationHandler then(VerificationHandler handler) {
        next = handler;
        return handler;
    }

    List<Result> verify(AssistanceRequest request, PartnerOrganization partner) {
        List<Result> results = new ArrayList<>();
        verify(request, partner, results);
        return results;
    }

    private void verify(AssistanceRequest request, PartnerOrganization partner, List<Result> results) {
        String reason = rejectionReason(request, partner);
        results.add(new Result(getClass().getSimpleName(), reason));
        // Pass to the next handler only when this check succeeds.
        if (reason == null && next != null) {
            next.verify(request, partner, results);
        }
    }

    abstract String rejectionReason(AssistanceRequest request, PartnerOrganization partner);

    static class RequiredFieldsCheck extends VerificationHandler {
        @Override
        String rejectionReason(AssistanceRequest request, PartnerOrganization partner) {
            if (request.requester().isBlank() || request.address() == null || request.address().isBlank()) {
                return "A requester name and delivery address are required.";
            }
            return request.lines().isEmpty() ? "Add a catalog item and quantity before approving." : null;
        }
    }

    static class PartnerEligibilityCheck extends VerificationHandler {
        @Override
        String rejectionReason(AssistanceRequest request, PartnerOrganization partner) {
            return request.partnerId() != null && (partner == null || !partner.isActive())
                    ? "The submitting partner must be active." : null;
        }
    }

    static class ColdStorageCheck extends VerificationHandler {
        @Override
        String rejectionReason(AssistanceRequest request, PartnerOrganization partner) {
            return partner == null || !partner.hasColdStorage()
                    ? "Refrigerated food requires a partner with cold storage." : null;
        }
    }

    static class ShelterProgramCheck extends VerificationHandler {
        @Override
        String rejectionReason(AssistanceRequest request, PartnerOrganization partner) {
            return partner == null || !partner.isShelterProgramApproved()
                    ? "Shelter requests require a partner approved for the shelter program." : null;
        }
    }

    static VerificationHandler forRequest(AssistanceRequest request) {
        VerificationHandler first = new RequiredFieldsCheck();
        VerificationHandler eligibility = first.then(new PartnerEligibilityCheck());
        // Add the check for this request type after the common checks.
        if (request.type() == RequestType.FOOD && request.refrigerated()) {
            eligibility.then(new ColdStorageCheck());
        } else if (request.type() == RequestType.SHELTER) {
            eligibility.then(new ShelterProgramCheck());
        }
        return first;
    }
}
