package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.DonationDelivery;
import com.example.carelink.model.DonationStatus;
import com.example.carelink.service.InventoryService;
import javafx.collections.FXCollections;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.TableView;

import java.sql.SQLException;
import java.util.List;

/** Donor view: active EXPECTED pledges that can still be cancelled before warehouse receipt. */
public class MyDonationsPage {

    private final Account account;
    private final InventoryService inventoryService;
    private final TableView<DonationDelivery> table = new TableView<>();

    public MyDonationsPage(Account account, InventoryService inventoryService) {
        this.account = account;
        this.inventoryService = inventoryService;
    }

    public Node build() {
        table.getColumns().addAll(
                UiKit.<DonationDelivery>column("ID", 50, d -> String.valueOf(d.getDonationId())),
                UiKit.<DonationDelivery>column("Status", 100, d -> d.getStatus().name()),
                UiKit.<DonationDelivery>column("Created / Updated", 145, d -> d.getReceivedAt() == null ? "" : d.getReceivedAt()),
                UiKit.<DonationDelivery>wrappedColumn("Pledge Details", 380, d -> UiKit.formatPledgeDisplay(d.getNotes()))
        );
        UiKit.fit(table);
        table.setPrefHeight(260);

        Button cancelBtn = UiKit.secondary("Cancel Selected Pledge");
        cancelBtn.setOnAction(e -> cancelSelected());

        reload();
        return UiKit.page("DONOR", "My Donations",
                "Track your pending (EXPECTED) donation pledges awaiting warehouse arrival.",
                UiKit.card("Pending pledges", table, cancelBtn));
    }

    private void reload() {
        try {
            List<DonationDelivery> expected = inventoryService.getDonationsForDonor(account).stream()
                    .filter(d -> d.getStatus() == DonationStatus.EXPECTED)
                    .toList();
            table.setItems(FXCollections.observableArrayList(expected));
            table.refresh();
        } catch (SecurityException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void cancelSelected() {
        DonationDelivery selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            UiKit.error(new IllegalArgumentException("Select a pledge first."));
            return;
        }
        try {
            inventoryService.cancelDonorPledge(account, selected.getDonationId());
            reload();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }
}
