package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.Delivery;
import com.example.carelink.model.DeliveryAction;
import com.example.carelink.model.DispatchLogRow;
import com.example.carelink.service.AvailabilityService;
import com.example.carelink.service.CancelDispatch;
import com.example.carelink.service.ConfirmHandoff;
import com.example.carelink.service.DeliveryService;
import com.example.carelink.service.DispatchCommandExecutor;
import com.example.carelink.service.DispatchService;
import com.example.carelink.service.RetryDispatch;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.List;

public class DeliveriesPage {
    private final Account account;
    private final DeliveryService deliveryService;
    private final DispatchService dispatchService;
    private final AvailabilityService availabilityService;
    private final DispatchCommandExecutor executor = new DispatchCommandExecutor();
    private final TableView<Delivery> table = new TableView<>();
    private final TableView<DispatchLogRow> historyTable = new TableView<>();
    private final Label status = new Label();

    public DeliveriesPage(Account account, DeliveryService deliveryService,
                          DispatchService dispatchService, AvailabilityService availabilityService) {
        this.account = account;
        this.deliveryService = deliveryService;
        this.dispatchService = dispatchService;
        this.availabilityService = availabilityService;
    }

    public Node build() {
        table.getColumns().setAll(
                UiKit.column("Delivery #", 80, d -> String.valueOf(d.getDeliveryId())),
                UiKit.column("Allocation #", 90, d -> String.valueOf(d.getAllocationId())),
                UiKit.column("State", 110, Delivery::getStateCode),
                UiKit.column("Scheduled", 145, Delivery::getScheduledAt),
                UiKit.column("Picked Up", 145, d -> d.getPickedUpAt() == null ? "-" : d.getPickedUpAt()),
                UiKit.column("Handed Off", 145, d -> d.getHandedOffAt() == null ? "-" : d.getHandedOffAt()),
                UiKit.wrappedColumn("Failure", 180, d -> d.getFailureReason() == null ? "-" : d.getFailureReason()));
        table.setPrefHeight(260);
        UiKit.fit(table);

        historyTable.getColumns().setAll(
                UiKit.column("Action #", 70, r -> String.valueOf(r.dispatchActionId())),
                UiKit.column("Delivery #", 80, r -> String.valueOf(r.deliveryId())),
                UiKit.column("Command", 150, DispatchLogRow::commandName),
                UiKit.column("By", 130, DispatchLogRow::executedByName),
                UiKit.column("Result", 75, DispatchLogRow::result),
                UiKit.wrappedColumn("Details", 220, DispatchLogRow::details),
                UiKit.column("Time", 140, DispatchLogRow::executedAt));
        historyTable.setPrefHeight(220);
        UiKit.fit(historyTable);

        Button refresh = UiKit.secondary("Refresh");
        Button handoff = UiKit.primary("Confirm handoff");
        Button cancel = UiKit.secondary("Cancel dispatch");
        Button retry = UiKit.secondary("Retry dispatch");
        refresh.setOnAction(e -> refresh());
        handoff.setOnAction(e -> runHandoff());
        cancel.setOnAction(e -> runCancel());
        retry.setOnAction(e -> runRetry());

        table.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, delivery) -> {
            boolean selected = delivery != null;
            handoff.setDisable(!selected || !delivery.canPerform(DeliveryAction.HAND_OFF));
            cancel.setDisable(!selected || !delivery.canPerform(DeliveryAction.CANCEL));
            retry.setDisable(!selected || !delivery.canPerform(DeliveryAction.RETRY));
        });

        status.setWrapText(true);
        status.setStyle("-fx-text-fill: " + UiKit.NAVY + "; -fx-font-weight: bold;");
        refresh();
        FlowPane actions = new FlowPane(8, 8, refresh, handoff, cancel, retry);
        actions.setPrefWrapLength(800);

        return UiKit.page("DISPATCH", "Deliveries & Dispatch",
                "Schedule, cancel, retry, and confirm relief deliveries. All actions are audited in dispatch history.",
                UiKit.card("Delivery lifecycle", table, actions, status),
                UiKit.card("Dispatch history", historyTable));
    }

    private void refresh() {
        try {
            table.getItems().setAll(deliveryService.listAll(account));
            historyTable.getItems().setAll(dispatchService.getDispatchHistory(account));
            status.setText("Deliveries and dispatch history refreshed.");
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void runHandoff() {
        Delivery delivery = table.getSelectionModel().getSelectedItem();
        if (delivery == null) return;
        try {
            executor.execute(account, new ConfirmHandoff(dispatchService, delivery.getDeliveryId()));
            status.setText("Handoff confirmed for Delivery #" + delivery.getDeliveryId() + ".");
            refresh();
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void runCancel() {
        Delivery delivery = table.getSelectionModel().getSelectedItem();
        if (delivery == null) return;
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Cancel dispatch");
        dialog.setHeaderText("Enter a cancellation reason");
        String reason = dialog.showAndWait().orElse(null);
        if (reason == null) return;
        try {
            executor.execute(account, new CancelDispatch(dispatchService, delivery.getDeliveryId(), reason));
            status.setText("Dispatch #" + delivery.getDeliveryId() + " cancelled.");
            refresh();
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void runRetry() {
        Delivery delivery = table.getSelectionModel().getSelectedItem();
        if (delivery == null) return;
        try {
            executor.execute(account, new RetryDispatch(dispatchService, delivery.getDeliveryId()));
            status.setText("Dispatch #" + delivery.getDeliveryId() + " retried.");
            refresh();
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }
}
