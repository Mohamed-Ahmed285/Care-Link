package com.example.carelink.service;

import com.example.carelink.dao.AccountDAO;
import com.example.carelink.dao.VolunteerDAO;
import com.example.carelink.model.Account;
import com.example.carelink.model.Role;
import com.example.carelink.model.Volunteer;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public class VolunteerService {

    private final VolunteerDAO volunteerDAO;
    private final AccountDAO accountDAO;

    public VolunteerService(VolunteerDAO volunteerDAO, AccountDAO accountDAO) {
        this.volunteerDAO = volunteerDAO;
        this.accountDAO = accountDAO;
    }

    public void createVolunteer(Account currentAccount, Volunteer volunteer) throws SQLException {
        PermissionService.requireCoordinator(currentAccount, "Only coordinators can create volunteer profiles.");

        if (volunteer == null) {
            throw new IllegalArgumentException("Volunteer cannot be null.");
        }
        if (volunteer.getAccountId() <= 0) {
            throw new IllegalArgumentException("Invalid account ID.");
        }

        Account targetAccount = accountDAO.getAccountById(volunteer.getAccountId())
                .orElseThrow(() -> new IllegalArgumentException("Account does not exist."));

        if (targetAccount.getRole() != Role.VOLUNTEER) {
            throw new IllegalArgumentException("The account must have the VOLUNTEER role.");
        }
        if (volunteerDAO.getVolunteerByAccountId(volunteer.getAccountId()).isPresent()) {
            throw new IllegalArgumentException("This account is already registered as a volunteer.");
        }
        volunteerDAO.addVolunteer(volunteer);
    }

    public List<Volunteer> getAllVolunteers(Account currentAccount) throws SQLException {
        PermissionService.requireCoordinator(currentAccount, "Only coordinators can view all volunteers.");
        return volunteerDAO.getAllVolunteers();
    }

    public Optional<Volunteer> getVolunteerByAccountId(Account currentAccount, int accountId) throws SQLException {
        if (currentAccount == null) {
            throw new SecurityException("Login is required.");
        }
        if (accountId <= 0) {
            throw new IllegalArgumentException("Invalid account ID.");
        }
        boolean ownProfile = currentAccount.getRole() == Role.VOLUNTEER
                && currentAccount.getAccountId() == accountId;
        if (!PermissionService.isCoordinator(currentAccount) && !ownProfile) {
            throw new SecurityException("You are not allowed to view this volunteer profile.");
        }
        return volunteerDAO.getVolunteerByAccountId(accountId);
    }
}
