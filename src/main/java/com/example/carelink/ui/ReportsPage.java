package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.DeliveryOutcomeSummary;
import com.example.carelink.model.DispatchLogRow;
import com.example.carelink.model.InventoryReportRow;
import com.example.carelink.model.PendingNeedRow;
import com.example.carelink.service.ReportService;
import javafx.collections.FXCollections;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.sql.SQLException;

/** Coordinator view: Inventory, Pending Needs, and Delivery Outcomes reports. */
public class ReportsPage {

    private final Account account;
    private final ReportService reportService;

    private final TableView<InventoryReportRow> inventoryTable = new TableView<>();
    private final TableView<PendingNeedRow> needsTable = new TableView<>();
    private final TableView<DispatchLogRow> dispatchTable = new TableView<>();
    private final Label deliverySummaryLabel = new Label();

    public ReportsPage(Account account, ReportService reportService) {
        this.account = account;
        this.reportService = reportService;
    }

    public Node build() {
        inventoryTable.getColumns().addAll(
                UiKit.<InventoryReportRow>column("Item", 150, InventoryReportRow::itemName),
                UiKit.<InventoryReportRow>column("Category", 100, InventoryReportRow::category),
                UiKit.<InventoryReportRow>column("Unit", 70, InventoryReportRow::unit),
                UiKit.<InventoryReportRow>column("On Hand", 80, r -> String.valueOf(r.totalOnHand())),
                UiKit.<InventoryReportRow>column("Reserved", 80, r -> String.valueOf(r.totalReserved())),
                UiKit.<InventoryReportRow>column("Usable", 80, r -> String.valueOf(r.usableQuantity())),
                UiKit.<InventoryReportRow>column("Expired / Damaged", 120, r -> String.valueOf(r.expiredOrDamagedQuantity()))
        );
        UiKit.fit(inventoryTable);
        inventoryTable.setPrefHeight(340);

        needsTable.getColumns().addAll(
                UiKit.<PendingNeedRow>column("Req #", 55, r -> String.valueOf(r.requestId())),
                UiKit.<PendingNeedRow>column("Requester", 130, PendingNeedRow::requesterName),
                UiKit.<PendingNeedRow>column("Partner", 140, PendingNeedRow::partnerName),
                UiKit.<PendingNeedRow>column("Type", 85, PendingNeedRow::requestType),
                UiKit.<PendingNeedRow>column("Urgency", 65, r -> String.valueOf(r.urgency())),
                UiKit.<PendingNeedRow>column("Status", 125, PendingNeedRow::requestStatus),
                UiKit.<PendingNeedRow>column("Item / Details", 150, PendingNeedRow::itemName),
                UiKit.<PendingNeedRow>column("Req Qty", 70, r -> String.valueOf(r.requestedQuantity())),
                UiKit.<PendingNeedRow>column("Shortage", 75, r -> String.valueOf(r.openShortageQuantity()))
        );
        UiKit.fit(needsTable);
        needsTable.setPrefHeight(340);

        deliverySummaryLabel.setStyle("-fx-font-size: 13px; -fx-font-weight: bold; -fx-text-fill: " + UiKit.NAVY + ";");
        dispatchTable.getColumns().addAll(
                UiKit.<DispatchLogRow>column("Action #", 65, r -> String.valueOf(r.dispatchActionId())),
                UiKit.<DispatchLogRow>column("Delivery #", 75, r -> String.valueOf(r.deliveryId())),
                UiKit.<DispatchLogRow>column("Command", 135, DispatchLogRow::commandName),
                UiKit.<DispatchLogRow>column("Executed By", 130, DispatchLogRow::executedByName),
                UiKit.<DispatchLogRow>column("Result", 80, DispatchLogRow::result),
                UiKit.<DispatchLogRow>column("Details", 180, DispatchLogRow::details),
                UiKit.<DispatchLogRow>column("Time", 135, DispatchLogRow::executedAt)
        );
        UiKit.fit(dispatchTable);
        dispatchTable.setPrefHeight(290);

        Tab invTab = new Tab("Inventory Report", UiKit.card("Current stock health", inventoryTable));
        Tab needsTab = new Tab("Pending Needs", UiKit.card("Open requests & shortages", needsTable));
        Tab delivTab = new Tab("Delivery Outcomes",
                new VBox(12, UiKit.card("Delivery state counts", deliverySummaryLabel),
                        UiKit.card("Recent dispatch history", dispatchTable)));
        for (Tab tab : new Tab[]{invTab, needsTab, delivTab}) {
            tab.setClosable(false);
        }

        Button refreshBtn = UiKit.primary("Refresh Reports");
        refreshBtn.setOnAction(e -> reload());

        reload();
        return UiKit.page("REPORTING", "Operational Reports",
                "Read-only reports across committed SQLite records: inventory levels, pending needs, and delivery outcomes.",
                new HBox(refreshBtn),
                new TabPane(invTab, needsTab, delivTab));
    }

    private void reload() {
        try {
            inventoryTable.setItems(FXCollections.observableArrayList(reportService.getInventoryReport(account)));
            needsTable.setItems(FXCollections.observableArrayList(reportService.getPendingNeedsReport(account)));
            DeliveryOutcomeSummary summary = reportService.getDeliveryOutcomesReport(account);
            deliverySummaryLabel.setText(String.format(
                    "Total Deliveries: %d   |   Scheduled: %d   |   Picked Up: %d   |   Failed: %d   |   Handed Off: %d",
                    summary.totalDeliveries(), summary.scheduledCount(), summary.pickedUpCount(),
                    summary.failedCount(), summary.handedOffCount()));
            dispatchTable.setItems(FXCollections.observableArrayList(summary.recentDispatchActions()));
        } catch (SecurityException | SQLException e) {
            UiKit.error(e);
        }
    }
}
