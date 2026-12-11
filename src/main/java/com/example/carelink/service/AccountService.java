package com.example.carelink.service;

import com.example.carelink.dao.AccountDAO;
import com.example.carelink.dao.VolunteerDAO;
import com.example.carelink.model.Account;
import com.example.carelink.model.Role;
import com.example.carelink.model.Volunteer;

import java.sql.SQLException;
import java.util.List;

public class AccountService {

    private static final String EMAIL_PATTERN = "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$";
    private static final int MIN_PASSWORD_LENGTH = 6;

    private final AccountDAO accountDAO;
    private final VolunteerDAO volunteerDAO;

    public AccountService(AccountDAO accountDAO, VolunteerDAO volunteerDAO) {
        this.accountDAO = accountDAO;
        this.volunteerDAO = volunteerDAO;
    }

    /** Self-registration: only donors and volunteers may sign up. */
    public void createAccount(Account account) throws SQLException {
        if (account == null) {
            throw new IllegalArgumentException("Account cannot be null");
        }
        if (account.getRole() != Role.DONOR && account.getRole() != Role.VOLUNTEER) {
            throw new SecurityException("This role cannot be registered through signup.");
        }
        register(account);
    }

    /** Coordinators can create accounts for any role, including warehouse staff and other coordinators. */
    public void createAccountAsCoordinator(Account coordinator, Account account) throws SQLException {
        PermissionService.requireCoordinator(coordinator, "Only coordinators can create staff accounts.");
        if (account == null) {
            throw new IllegalArgumentException("Account cannot be null");
        }
        register(account);
    }

    private void register(Account account) throws SQLException {
        if (account.getFullName() == null || account.getFullName().isBlank()) {
            throw new IllegalArgumentException("Full name is required");
        }
        if (account.getEmail() == null || account.getEmail().isBlank()) {
            throw new IllegalArgumentException("Email is required");
        }
        if (!account.getEmail().trim().matches(EMAIL_PATTERN)) {
            throw new IllegalArgumentException("Invalid email format");
        }
        if (account.getPassword() == null || account.getPassword().isBlank()) {
            throw new IllegalArgumentException("Password is required");
        }
        if (account.getPassword().length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
        }
        if (account.getRole() == null) {
            throw new IllegalArgumentException("Role is required");
        }

        String normalizedEmail = account.getEmail().trim().toLowerCase();
        if (accountDAO.getAccountByEmail(normalizedEmail).isPresent()) {
            throw new IllegalArgumentException("An account with this email already exists");
        }

        Account normalizedAccount = new Account(account.getFullName().trim(), normalizedEmail,
                account.getPassword(), account.getRole(),
                account.getPhone() == null || account.getPhone().isBlank() ? null : account.getPhone().trim());
        accountDAO.addAccount(normalizedAccount);
        account.setAccountId(normalizedAccount.getAccountId());

        // Every volunteer account gets a volunteer profile so availability can be recorded.
        if (account.getRole() == Role.VOLUNTEER) {
            volunteerDAO.addVolunteer(new Volunteer(normalizedAccount.getAccountId(), null));
        }
    }

    public Account login(String email, String password) throws SQLException {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Email is required");
        }
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("Password is required");
        }
        Account account = accountDAO.getAccountByEmail(email.trim().toLowerCase()).orElse(null);
        if (account == null || !password.equals(account.getPassword())) {
            return null;
        }
        // The caller checks account.isActive().
        return account;
    }

    public List<Account> getAllAccounts(Account coordinator) throws SQLException {
        PermissionService.requireCoordinator(coordinator, "Only coordinators can view all accounts.");
        return accountDAO.getAllAccounts();
    }

    public void setActive(Account coordinator, int accountId, boolean active) throws SQLException {
        PermissionService.requireCoordinator(coordinator, "Only coordinators can change account status.");
        if (accountId == coordinator.getAccountId() && !active) {
            throw new IllegalArgumentException("You cannot deactivate your own account.");
        }
        accountDAO.getAccountById(accountId)
                .orElseThrow(() -> new IllegalArgumentException("Account does not exist."));
        accountDAO.setActive(accountId, active);
    }
}
