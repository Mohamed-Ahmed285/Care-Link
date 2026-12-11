package com.example.carelink.service;

import com.example.carelink.dao.PartnerDAO;
import com.example.carelink.model.Account;
import com.example.carelink.model.PartnerOrganization;

import java.sql.SQLException;
import java.util.List;

public class PartnerService {

    private static final String EMAIL_PATTERN = "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$";

    private final PartnerDAO partnerDAO;

    public PartnerService(PartnerDAO partnerDAO) {
        this.partnerDAO = partnerDAO;
    }

    public void createPartner(Account account, PartnerOrganization partner) throws SQLException {
        checkCoordinator(account);
        validate(partner);
        if (partnerDAO.getPartnerByName(partner.getPartnerName().trim()) != null) {
            throw new IllegalArgumentException("A partner with this name already exists");
        }
        partnerDAO.addPartner(partner);
    }

    /** Also used to correct eligibility data (cold storage, shelter program). */
    public void updatePartner(Account account, PartnerOrganization partner) throws SQLException {
        checkCoordinator(account);
        validate(partner);
        if (partner.getPartnerId() <= 0 || partnerDAO.getPartnerById(partner.getPartnerId()).isEmpty()) {
            throw new IllegalArgumentException("Partner does not exist");
        }
        PartnerOrganization sameName = partnerDAO.getPartnerByName(partner.getPartnerName().trim());
        if (sameName != null && sameName.getPartnerId() != partner.getPartnerId()) {
            throw new IllegalArgumentException("A partner with this name already exists");
        }
        partnerDAO.updatePartner(partner);
    }

    public List<PartnerOrganization> getAllPartners(Account account) throws SQLException {
        checkCoordinator(account);
        return partnerDAO.getAllPartners();
    }

    private void checkCoordinator(Account account) {
        PermissionService.requireCoordinator(account, "Only coordinators can manage partners.");
    }

    private void validate(PartnerOrganization partner) {
        if (partner == null) {
            throw new IllegalArgumentException("Partner cannot be null");
        }
        if (partner.getPartnerName() == null || partner.getPartnerName().isBlank()) {
            throw new IllegalArgumentException("Partner name is required");
        }
        if (partner.getPartnerType() == null || partner.getPartnerType().isBlank()) {
            throw new IllegalArgumentException("Partner type is required");
        }
        String email = partner.getContactEmail();
        if (email != null && !email.isBlank() && !email.matches(EMAIL_PATTERN)) {
            throw new IllegalArgumentException("Invalid contact email");
        }
    }
}
