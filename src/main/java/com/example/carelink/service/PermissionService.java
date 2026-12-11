package com.example.carelink.service;

import com.example.carelink.dao.AccountDAO;
import com.example.carelink.dao.PermissionDAO;
import com.example.carelink.model.Account;
import com.example.carelink.model.Permission;
import com.example.carelink.model.Role;

import java.sql.SQLException;
import java.util.EnumSet;
import java.util.Set;

/**
 * Single place for access rules, enforced in the service layer.
 * Coordinators hold every permission; other staff get INTAKE / REVIEW /
 * DISPATCH from a coordinator.
 */
public class PermissionService {

    private final PermissionDAO permissionDAO;
    private final AccountDAO accountDAO;

    public PermissionService(PermissionDAO permissionDAO, AccountDAO accountDAO) {
        this.permissionDAO = permissionDAO;
        this.accountDAO = accountDAO;
    }

    public static boolean isCoordinator(Account account) {
        return account != null && account.isActive() && account.getRole() == Role.COORDINATOR;
    }

    public static void requireCoordinator(Account account, String message) {
        if (!isCoordinator(account)) {
            throw new SecurityException(message);
        }
    }

    public boolean hasPermission(Account account, Permission permission) throws SQLException {
        if (account == null || !account.isActive()) {
            return false;
        }
        if (account.getRole() == Role.COORDINATOR) {
            return true;
        }
        return permissionDAO.getPermissions(account.getAccountId()).contains(permission);
    }

    public void requirePermission(Account account, Permission permission, String message) throws SQLException {
        if (!hasPermission(account, permission)) {
            throw new SecurityException(message);
        }
    }

    public Set<Permission> getPermissions(Account account) throws SQLException {
        if (account == null) {
            return EnumSet.noneOf(Permission.class);
        }
        if (account.getRole() == Role.COORDINATOR) {
            return EnumSet.allOf(Permission.class);
        }
        return permissionDAO.getPermissions(account.getAccountId());
    }

    public void grant(Account coordinator, int accountId, Permission permission) throws SQLException {
        requireCoordinator(coordinator, "Only coordinators can assign roles.");
        checkTarget(accountId);
        permissionDAO.grant(accountId, permission);
    }

    public void revoke(Account coordinator, int accountId, Permission permission) throws SQLException {
        requireCoordinator(coordinator, "Only coordinators can assign roles.");
        checkTarget(accountId);
        permissionDAO.revoke(accountId, permission);
    }

    private void checkTarget(int accountId) throws SQLException {
        Account target = accountDAO.getAccountById(accountId)
                .orElseThrow(() -> new IllegalArgumentException("Account does not exist."));
        if (target.getRole() == Role.COORDINATOR) {
            throw new IllegalArgumentException("Coordinators already hold every permission.");
        }
    }
}
