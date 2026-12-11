package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.PartnerOrganization;
import com.example.carelink.service.PartnerService;
import javafx.collections.FXCollections;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

import java.sql.SQLException;

/** Partner organizations: list, add, edit, deactivate and correct eligibility data. */
public class PartnersPage {

    private final Account account;
    private final PartnerService service;

    private final TableView<PartnerOrganization> table = new TableView<>();
    private final TextField nameField = new TextField();
    private final ComboBox<String> typeBox = new ComboBox<>();
    private final TextField addressField = new TextField();
    private final TextField contactField = new TextField();
    private final TextField emailField = new TextField();
    private final TextField phoneField = new TextField();
    private final CheckBox coldStorageBox = new CheckBox("Has cold storage (needed for refrigerated food)");
    private final CheckBox shelterBox = new CheckBox("Approved for the shelter program");
    private final CheckBox activeBox = new CheckBox("Active");
    private PartnerOrganization selected;

    public PartnersPage(Account account, PartnerService service) {
        this.account = account;
        this.service = service;
    }

    public Node build() {
        table.getColumns().addAll(
                UiKit.<PartnerOrganization>column("ID", 45, p -> String.valueOf(p.getPartnerId())),
                UiKit.<PartnerOrganization>column("Name", 170, PartnerOrganization::getPartnerName),
                UiKit.<PartnerOrganization>column("Type", 130, PartnerOrganization::getPartnerType),
                UiKit.<PartnerOrganization>column("Address", 140, p -> nullToEmpty(p.getAddress())),
                UiKit.<PartnerOrganization>column("Contact", 120, p -> nullToEmpty(p.getContactName())),
                UiKit.<PartnerOrganization>column("Cold storage", 90, p -> UiKit.yesNo(p.hasColdStorage())),
                UiKit.<PartnerOrganization>column("Shelter OK", 85, p -> UiKit.yesNo(p.isShelterProgramApproved())),
                UiKit.<PartnerOrganization>column("Active", 60, p -> UiKit.yesNo(p.isActive())));
        UiKit.fit(table);
        table.setPrefHeight(230);
        table.getSelectionModel().selectedItemProperty().addListener((obs, old, p) -> select(p));

        typeBox.setEditable(true);
        typeBox.setItems(FXCollections.observableArrayList("FOOD_BANK", "COMMUNITY_CENTER", "SHELTER", "OTHER"));
        typeBox.setValue("OTHER");
        activeBox.setSelected(true);

        GridPane form = new GridPane();
        form.setHgap(14);
        form.setVgap(8);
        addField(form, 0, 0, "Partner name", nameField);
        addField(form, 1, 0, "Type", typeBox);
        addField(form, 0, 2, "Address", addressField);
        addField(form, 1, 2, "Contact name", contactField);
        addField(form, 0, 4, "Contact email", emailField);
        addField(form, 1, 4, "Contact phone", phoneField);
        for (Node n : new Node[]{nameField, typeBox, addressField, contactField, emailField, phoneField}) {
            GridPane.setHgrow(n, javafx.scene.layout.Priority.ALWAYS);
            if (n instanceof Region r) r.setMaxWidth(Double.MAX_VALUE);
        }

        Button add = UiKit.primary("Add partner");
        Button save = UiKit.primary("Save changes");
        Button clear = UiKit.secondary("Clear form");
        add.setOnAction(e -> add());
        save.setOnAction(e -> save());
        clear.setOnAction(e -> table.getSelectionModel().clearSelection());

        reload();
        return UiKit.page("PARTNER MANAGEMENT", "Partners",
                "Manage partner organizations and keep their eligibility data up to date. "
                        + "Selecting a partner lets you correct it and save.",
                UiKit.card("Partner organizations", table),
                UiKit.card("Partner details", form, coldStorageBox, shelterBox, activeBox,
                        new HBox(10, add, save, clear)));
    }

    private void addField(GridPane grid, int col, int row, String label, Node field) {
        grid.add(UiKit.fieldLabel(label), col, row);
        grid.add(field, col, row + 1);
    }

    private void select(PartnerOrganization p) {
        selected = p;
        if (p == null) {
            nameField.clear();
            typeBox.setValue("OTHER");
            addressField.clear();
            contactField.clear();
            emailField.clear();
            phoneField.clear();
            coldStorageBox.setSelected(false);
            shelterBox.setSelected(false);
            activeBox.setSelected(true);
            return;
        }
        nameField.setText(p.getPartnerName());
        typeBox.setValue(p.getPartnerType());
        addressField.setText(nullToEmpty(p.getAddress()));
        contactField.setText(nullToEmpty(p.getContactName()));
        emailField.setText(nullToEmpty(p.getContactEmail()));
        phoneField.setText(nullToEmpty(p.getContactPhone()));
        coldStorageBox.setSelected(p.hasColdStorage());
        shelterBox.setSelected(p.isShelterProgramApproved());
        activeBox.setSelected(p.isActive());
    }

    private void apply(PartnerOrganization p) {
        p.setPartnerName(nameField.getText() == null ? null : nameField.getText().trim());
        p.setPartnerType(typeBox.getEditor().getText() == null ? null
                : typeBox.getEditor().getText().trim().toUpperCase().replace(' ', '_'));
        p.setAddress(blankToNull(addressField.getText()));
        p.setContactName(blankToNull(contactField.getText()));
        p.setContactEmail(blankToNull(emailField.getText()));
        p.setContactPhone(blankToNull(phoneField.getText()));
        p.setHasColdStorage(coldStorageBox.isSelected());
        p.setShelterProgramApproved(shelterBox.isSelected());
        p.setActive(activeBox.isSelected());
    }

    private void add() {
        try {
            PartnerOrganization p = new PartnerOrganization(null, null, null, null, null, null);
            apply(p);
            service.createPartner(account, p);
            reload();
            table.getSelectionModel().clearSelection();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void save() {
        if (selected == null) {
            UiKit.error(new IllegalArgumentException("Select a partner in the table first."));
            return;
        }
        try {
            apply(selected);
            service.updatePartner(account, selected);
            int id = selected.getPartnerId();
            reload();
            table.getItems().stream().filter(p -> p.getPartnerId() == id).findFirst()
                    .ifPresent(p -> table.getSelectionModel().select(p));
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
            reload();
        }
    }

    private void reload() {
        try {
            table.setItems(FXCollections.observableArrayList(service.getAllPartners(account)));
        } catch (SecurityException | SQLException e) {
            UiKit.error(e);
        }
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
