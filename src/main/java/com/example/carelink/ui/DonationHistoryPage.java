package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.DonationDelivery;
import com.example.carelink.model.DonationStatus;
import com.example.carelink.service.InventoryService;
import javafx.collections.FXCollections;
import javafx.scene.Node;
import javafx.scene.control.TableView;

import java.sql.SQLException;
import java.util.List;

/** Donor view: completed (RECEIVED) and cancelled donations. */
public class DonationHistoryPage {

    private final Account account;
    private final InventoryService inventoryService;
    private final TableView<DonationDelivery> donationsTable = new TableView<>();

    public DonationHistoryPage(Account account, InventoryService inventoryService) {
        this.account = account;
        this.inventoryService = inventoryService;
    }

    public Node build() {
        donationsTable.getColumns().addAll(
                UiKit.<DonationDelivery>column("ID", 50, d -> String.valueOf(d.getDonationId())),
                UiKit.<DonationDelivery>column("Status", 95, d -> d.getStatus().name()),
                UiKit.<DonationDelivery>column("Received At", 140, d -> d.getReceivedAt() == null ? "" : d.getReceivedAt()),
                UiKit.<DonationDelivery>column("Received By", 130, d -> d.getReceivedByName() == null ? "-" : d.getReceivedByName()),
                UiKit.<DonationDelivery>column("Lots", 55, d -> String.valueOf(d.getLotCount())),
                UiKit.<DonationDelivery>column("Total Qty", 75, d -> String.valueOf(d.getTotalQuantity())),
                UiKit.<DonationDelivery>wrappedColumn("Notes", 240, d -> UiKit.formatPledgeDisplay(d.getNotes()))
        );
        UiKit.fit(donationsTable);
        donationsTable.setPrefHeight(340);

        reload();
        return UiKit.page("DONOR", "Donation History",
                "Past donations received by the warehouse or cancelled pledges.",
                UiKit.card("Completed & cancelled donations", donationsTable));
    }

    private void reload() {
        try {
            List<DonationDelivery> history = inventoryService.getDonationsForDonor(account).stream()
                    .filter(d -> d.getStatus() != DonationStatus.EXPECTED)
                    .toList();
            donationsTable.setItems(FXCollections.observableArrayList(history));
            donationsTable.refresh();
        } catch (SecurityException | SQLException e) {
            UiKit.error(e);
        }
    }
}
