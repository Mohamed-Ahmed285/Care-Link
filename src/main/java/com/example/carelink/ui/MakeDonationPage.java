package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.DonationDelivery;
import com.example.carelink.model.DonationItemLine;
import com.example.carelink.model.SupplyItem;
import com.example.carelink.service.InventoryService;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

/** Donor view: submit a single- or multi-item EXPECTED donation pledge for warehouse receipt. */
public class MakeDonationPage {

    private record DraftLine(SupplyItem item, int quantity, String expiryDate) {
    }

    private final Account account;
    private final InventoryService inventoryService;

    public MakeDonationPage(Account account, InventoryService inventoryService) {
        this.account = account;
        this.inventoryService = inventoryService;
    }

    public Node build() {
        ComboBox<SupplyItem> itemBox = new ComboBox<>();
        itemBox.setMaxWidth(Double.MAX_VALUE);
        TextField qtyField = new TextField();
        qtyField.setPromptText("Positive whole number");
        DatePicker expiryPicker = UiKit.datePicker("yyyy-MM-dd (optional)");
        expiryPicker.setMaxWidth(Double.MAX_VALUE);
        Label expiryLabel = UiKit.fieldLabel("Expected expiry date");
        itemBox.valueProperty().addListener((obs, old, item) -> {
            boolean required = item != null && item.requiresExpiry();
            expiryLabel.setText(required ? "EXPECTED EXPIRY DATE (REQUIRED)" : "EXPECTED EXPIRY DATE (OPTIONAL)");
            expiryPicker.setPromptText(required ? "yyyy-MM-dd (required)" : "yyyy-MM-dd (optional)");
        });

        ObservableList<DraftLine> draftLines = FXCollections.observableArrayList();
        TableView<DraftLine> draftTable = new TableView<>(draftLines);
        draftTable.getColumns().addAll(
                UiKit.<DraftLine>column("Supply Item", 190, l -> l.item().getItemName()),
                UiKit.<DraftLine>column("Unit", 80, l -> l.item().getUnit()),
                UiKit.<DraftLine>column("Quantity", 85, l -> String.valueOf(l.quantity())),
                UiKit.<DraftLine>column("Expiry Date", 115, l -> l.expiryDate() == null ? "None" : l.expiryDate())
        );
        UiKit.fit(draftTable);
        draftTable.setPrefHeight(135);
        draftTable.setPlaceholder(new Label("No items added yet. Add one or more items below."));

        TextArea notesArea = new TextArea();
        notesArea.setPromptText("Drop-off notes or packaging details (optional)");
        notesArea.setPrefRowCount(2);

        try {
            List<SupplyItem> active = inventoryService.getActiveItems(account);
            itemBox.setItems(FXCollections.observableArrayList(active));
            if (!active.isEmpty()) {
                itemBox.setValue(active.get(0));
            }
        } catch (SecurityException | SQLException e) {
            UiKit.error(e);
        }

        Button addItemBtn = UiKit.secondary("Add item to list");
        addItemBtn.setOnAction(e -> {
            try {
                DraftLine line = readLine(itemBox.getValue(), qtyField.getText(), expiryPicker);
                draftLines.add(line);
                qtyField.clear();
                UiKit.clearDate(expiryPicker);
            } catch (IllegalArgumentException ex) {
                UiKit.error(ex);
            }
        });

        Button removeItemBtn = UiKit.secondary("Remove selected item");
        removeItemBtn.setOnAction(e -> {
            DraftLine selected = draftTable.getSelectionModel().getSelectedItem();
            if (selected == null) {
                UiKit.error(new IllegalArgumentException("Select an item in the list first."));
                return;
            }
            draftLines.remove(selected);
        });

        Button submitBtn = UiKit.primary("Submit Donation Pledge");
        submitBtn.setOnAction(e -> {
            try {
                List<DonationItemLine> lines;
                if (draftLines.isEmpty() && qtyField.getText() != null && !qtyField.getText().isBlank()) {
                    DraftLine single = readLine(itemBox.getValue(), qtyField.getText(), expiryPicker);
                    lines = List.of(new DonationItemLine(
                            single.item().getItemId(), single.quantity(), single.expiryDate()));
                } else {
                    if (draftLines.isEmpty()) {
                        throw new IllegalArgumentException("Add at least one item to the donation.");
                    }
                    lines = draftLines.stream()
                            .map(d -> new DonationItemLine(d.item().getItemId(), d.quantity(), d.expiryDate()))
                            .toList();
                }

                DonationDelivery created = inventoryService.createDonorPledge(
                        account, lines, notesArea.getText());
                draftLines.clear();
                qtyField.clear();
                UiKit.clearDate(expiryPicker);
                notesArea.clear();
                UiKit.info("Donation submitted",
                        "Donation pledge #" + created.getDonationId() + " (" + lines.size()
                                + " item(s)) is now EXPECTED. Warehouse staff will verify and add it to stock on arrival.");
            } catch (SecurityException | IllegalArgumentException | SQLException ex) {
                UiKit.error(ex);
            }
        });

        VBox form = new VBox(10,
                new VBox(4, UiKit.fieldLabel("Supply item"), itemBox),
                new VBox(4, UiKit.fieldLabel("Quantity"), qtyField),
                new VBox(4, expiryLabel, expiryPicker),
                new HBox(10, addItemBtn, removeItemBtn),
                new VBox(4, UiKit.fieldLabel("Items in this donation"), draftTable),
                new VBox(4, UiKit.fieldLabel("Notes"), notesArea),
                submitBtn
        );

        return UiKit.page("DONOR", "Make Donation",
                "Pledge one or more supply items to the CareLink warehouse. Pledges start as EXPECTED until received by warehouse staff.",
                UiKit.card("New donation pledge", form));
    }

    private static DraftLine readLine(SupplyItem item, String qtyText, DatePicker expiryPicker) {
        if (item == null) {
            throw new IllegalArgumentException("Choose a supply item.");
        }
        int qty;
        try {
            qty = Integer.parseInt(qtyText == null ? "" : qtyText.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Quantity must be a whole number.");
        }
        if (qty <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero.");
        }
        String expiry = UiKit.dateText(expiryPicker);
        if (item.requiresExpiry() && expiry == null) {
            throw new IllegalArgumentException("Expiry date is required for " + item.getItemName() + ".");
        }
        if (expiry != null && LocalDate.parse(expiry).isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Expiry date cannot be in the past.");
        }
        return new DraftLine(item, qty, expiry);
    }
}
