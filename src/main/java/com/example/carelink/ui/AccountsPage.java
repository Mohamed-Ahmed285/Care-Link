package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.Permission;
import com.example.carelink.model.Role;
import com.example.carelink.service.AccountService;
import com.example.carelink.service.PermissionService;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Coordinator view: accounts, activation, staff creation and intake / review / dispatch roles. */
public class AccountsPage {

    private final Account account;
    private final AccountService accountService;
    private final PermissionService permissionService;

    private final TableView<Account> table = new TableView<>();
    private final Map<Permission, CheckBox> roleBoxes = new EnumMap<>(Permission.class);
    private final Label roleHint = new Label("Select a non-coordinator account to assign roles.");

    public AccountsPage(Account account, AccountService accountService, PermissionService permissionService) {
        this.account = account;
        this.accountService = accountService;
        this.permissionService = permissionService;
    }

    public Node build() {
        table.getColumns().addAll(
                UiKit.<Account>column("ID", 45, a -> String.valueOf(a.getAccountId())),
                UiKit.<Account>column("Name", 160, Account::getFullName),
                UiKit.<Account>column("Email", 200, Account::getEmail),
                UiKit.<Account>column("Account type", 130, a -> a.getRole().name()),
                UiKit.<Account>column("Active", 60, a -> UiKit.yesNo(a.isActive())),
                UiKit.<Account>column("Staff roles", 180, this::rolesText));
        UiKit.fit(table);
        table.setPrefHeight(220);
        table.getSelectionModel().selectedItemProperty().addListener((obs, old, a) -> showRoles(a));

        Button toggleActive = UiKit.secondary("Activate / deactivate selected");
        toggleActive.setOnAction(e -> toggleActive());

        HBox roleRow = new HBox(16);
        roleRow.setAlignment(Pos.CENTER_LEFT);
        for (Permission permission : Permission.values()) {
            CheckBox box = new CheckBox(label(permission));
            box.setDisable(true);
            roleBoxes.put(permission, box);
            roleRow.getChildren().add(box);
        }
        Button saveRoles = UiKit.primary("Save roles");
        saveRoles.setOnAction(e -> saveRoles());
        roleRow.getChildren().add(saveRoles);

        reload();
        return UiKit.page("ACCOUNTS", "Accounts & roles",
                "Create staff accounts and assign intake, review and dispatch roles. "
                        + "Coordinators automatically hold every role.",
                UiKit.card("All accounts", table, toggleActive),
                UiKit.card("Intake / review / dispatch roles", roleHint, roleRow),
                UiKit.card("Create an account", createForm()));
    }

    private Node createForm() {
        TextField name = new TextField();
        TextField email = new TextField();
        TextField phone = new TextField();
        PasswordField password = new PasswordField();
        ComboBox<Role> role = new ComboBox<>(FXCollections.observableArrayList(Role.values()));
        role.setValue(Role.WAREHOUSE_STAFF);
        password.setPromptText("min. 6 characters");
        Button create = UiKit.primary("Create account");
        create.setOnAction(e -> {
            try {
                accountService.createAccountAsCoordinator(account, new Account(name.getText(), email.getText(),
                        password.getText(), role.getValue(), phone.getText()));
                name.clear();
                email.clear();
                phone.clear();
                password.clear();
                reload();
            } catch (SecurityException | IllegalArgumentException | SQLException ex) {
                UiKit.error(ex);
            }
        });
        return new VBox(10,
                new HBox(10, new VBox(4, UiKit.fieldLabel("Full name"), name),
                        new VBox(4, UiKit.fieldLabel("Email"), email),
                        new VBox(4, UiKit.fieldLabel("Phone"), phone)),
                new HBox(10, new VBox(4, UiKit.fieldLabel("Password"), password),
                        new VBox(4, UiKit.fieldLabel("Account type"), role)),
                create);
    }

    private String label(Permission permission) {
        return switch (permission) {
            case INTAKE -> "Intake";
            case REVIEW -> "Review";
            case DISPATCH -> "Dispatch";
        };
    }

    private String rolesText(Account a) {
        try {
            Set<Permission> permissions = permissionService.getPermissions(a);
            if (a.getRole() == Role.COORDINATOR) {
                return "All (coordinator)";
            }
            return permissions.isEmpty() ? "-" : permissions.stream().map(this::label)
                    .collect(Collectors.joining(", "));
        } catch (SQLException e) {
            return "?";
        }
    }

    private void showRoles(Account selected) {
        boolean editable = selected != null && selected.getRole() != Role.COORDINATOR;
        roleHint.setText(selected == null ? "Select a non-coordinator account to assign roles."
                : editable ? "Roles for " + selected.getFullName()
                : selected.getFullName() + " is a coordinator and already holds every role.");
        try {
            Set<Permission> current = selected == null ? Set.of() : permissionService.getPermissions(selected);
            for (Map.Entry<Permission, CheckBox> entry : roleBoxes.entrySet()) {
                entry.getValue().setDisable(!editable);
                entry.getValue().setSelected(current.contains(entry.getKey()));
            }
        } catch (SQLException e) {
            UiKit.error(e);
        }
    }

    private void saveRoles() {
        Account selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            UiKit.error(new IllegalArgumentException("Select an account first."));
            return;
        }
        try {
            for (Map.Entry<Permission, CheckBox> entry : roleBoxes.entrySet()) {
                if (entry.getValue().isSelected()) {
                    permissionService.grant(account, selected.getAccountId(), entry.getKey());
                } else {
                    permissionService.revoke(account, selected.getAccountId(), entry.getKey());
                }
            }
            reloadKeepingSelection(selected.getAccountId());
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void toggleActive() {
        Account selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            UiKit.error(new IllegalArgumentException("Select an account first."));
            return;
        }
        try {
            accountService.setActive(account, selected.getAccountId(), !selected.isActive());
            reloadKeepingSelection(selected.getAccountId());
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void reloadKeepingSelection(int accountId) {
        reload();
        table.getItems().stream().filter(a -> a.getAccountId() == accountId).findFirst()
                .ifPresent(a -> table.getSelectionModel().select(a));
    }

    private void reload() {
        try {
            table.setItems(FXCollections.observableArrayList(accountService.getAllAccounts(account)));
        } catch (SecurityException | SQLException e) {
            UiKit.error(e);
        }
    }
}
