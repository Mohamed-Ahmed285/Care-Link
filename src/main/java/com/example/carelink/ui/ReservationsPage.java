package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.AllocationReservationView;
import com.example.carelink.model.Permission;
import com.example.carelink.service.AllocationService;
import com.example.carelink.service.PermissionService;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** Warehouse Staff view: inspect stock reservations, lot expiry warnings, and release unscheduled holds. */
public class ReservationsPage {

    private static final int EXPIRING_SOON_DAYS = 7;

    private final Account account;
    private final AllocationService allocations;
    private final PermissionService permissions;

    private final TableView<AllocationReservationView> table = new TableView<>();
    private final ComboBox<String> statusFilter = new ComboBox<>();
    private final Button releaseBtn = UiKit.secondary("Release reservation");
    private final Label summaryLabel = new Label("Loading reservations...");
    private final Label statusLabel = new Label();

    private List<AllocationReservationView> allRows = List.of();
    private boolean canReview;

    public ReservationsPage(Account account, AllocationService allocations, PermissionService permissions) {
        this.account = account;
        this.allocations = allocations;
        this.permissions = permissions;
    }

    public Node build() {
        summaryLabel.setWrapText(true);
        summaryLabel.setStyle("-fx-text-fill: " + UiKit.NAVY + "; -fx-font-weight: bold;");
        statusLabel.setWrapText(true);
        statusLabel.setStyle("-fx-text-fill: " + UiKit.NAVY + "; -fx-font-weight: bold;");

        statusFilter.getItems().setAll("ALL", "ACTIVE", "CONSUMED", "RELEASED");
        statusFilter.getSelectionModel().selectFirst();
        statusFilter.valueProperty().addListener((obs, oldVal, newVal) -> applyFilter());

        Button refreshBtn = UiKit.secondary("Refresh");
        refreshBtn.setOnAction(e -> refreshQuietly());

        releaseBtn.getStyleClass().add("danger-button");
        releaseBtn.setDisable(true);
        releaseBtn.setOnAction(e -> releaseSelected());

        configureColumns();
        table.setPlaceholder(new Label("No stock reservations found."));
        table.setPrefHeight(400);
        UiKit.fit(table);
        table.getSelectionModel().selectedItemProperty().addListener((obs, oldRow, selected) ->
                updateReleaseButton(selected));

        try {
            canReview = permissions.hasPermission(account, Permission.REVIEW);
            releaseBtn.setVisible(canReview);
            releaseBtn.setManaged(canReview);
            refresh();
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }

        FlowPane controls = new FlowPane(10, 8,
                new Label("Status filter:"), statusFilter, refreshBtn, releaseBtn);
        controls.setAlignment(Pos.CENTER_LEFT);

        VBox content = new VBox(12,
                UiKit.card("Reservation summary", summaryLabel, controls),
                UiKit.card("Lot reservations", table),
                statusLabel);

        return UiKit.page("WAREHOUSE", "Stock Reservations",
                "Monitor active, consumed, and released stock reservations across warehouse lots and spot expiring batches.",
                content);
    }

    private void configureColumns() {
        table.getColumns().setAll(
                UiKit.column("Alloc #", 60, r -> String.valueOf(r.allocationId())),
                UiKit.column("Req #", 55, r -> String.valueOf(r.requestId())),
                UiKit.column("Requester", 130, AllocationReservationView::requesterName),
                UiKit.column("Item", 125, AllocationReservationView::itemName),
                UiKit.column("Lot #", 55, r -> String.valueOf(r.lotId())),
                UiKit.column("Expiry", 90, r -> r.expiryDate() == null ? "No expiry" : r.expiryDate()),
                UiKit.column("Qty", 55, r -> String.valueOf(r.allocatedQuantity())),
                UiKit.column("Reservation", 90, AllocationReservationView::reservationStatus),
                UiKit.column("Delivery", 110, AllocationReservationView::deliveryState),
                UiKit.column("Expiry Alert", 135, ReservationsPage::expiryAlert)
        );
    }

    private void refresh() throws SQLException {
        AllocationReservationView prior = table.getSelectionModel().getSelectedItem();
        Integer priorAllocId = prior == null ? null : prior.allocationId();
        Integer priorLotId = prior == null ? null : prior.lotId();

        allRows = allocations.getAppliedAllocations(account);
        updateSummary();
        applyFilter();

        if (priorAllocId != null && priorLotId != null) {
            table.getItems().stream()
                    .filter(r -> r.allocationId() == priorAllocId && r.lotId() == priorLotId)
                    .findFirst()
                    .ifPresent(table.getSelectionModel()::select);
        }
        updateReleaseButton(table.getSelectionModel().getSelectedItem());
    }

    private void refreshQuietly() {
        try {
            refresh();
            statusLabel.setText("Reservations refreshed.");
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void applyFilter() {
        String selected = statusFilter.getValue();
        List<AllocationReservationView> filtered = new ArrayList<>();
        for (AllocationReservationView row : allRows) {
            if (selected == null || "ALL".equals(selected) || selected.equals(row.reservationStatus())) {
                filtered.add(row);
            }
        }
        table.getItems().setAll(filtered);
        updateReleaseButton(table.getSelectionModel().getSelectedItem());
    }

    private void updateSummary() {
        long activeCount = 0;
        int activeUnits = 0;
        long consumedCount = 0;
        int consumedUnits = 0;
        long expiryWarnings = 0;

        for (AllocationReservationView row : allRows) {
            if ("ACTIVE".equals(row.reservationStatus())) {
                activeCount++;
                activeUnits += row.allocatedQuantity();
                String alert = expiryAlert(row);
                if (alert.startsWith("EXPIRED") || alert.startsWith("EXPIRING SOON")) {
                    expiryWarnings++;
                }
            } else if ("CONSUMED".equals(row.reservationStatus())) {
                consumedCount++;
                consumedUnits += row.allocatedQuantity();
            }
        }

        summaryLabel.setText(allRows.isEmpty()
                ? "No stock reservations recorded yet."
                : String.format(
                        "Active: %d line(s) (%d unit(s))  |  Consumed: %d line(s) (%d unit(s))  |  Expiry alerts on active lots: %d",
                        activeCount, activeUnits, consumedCount, consumedUnits, expiryWarnings));
    }

    private void updateReleaseButton(AllocationReservationView selected) {
        boolean canRelease = canReview
                && selected != null
                && "ACTIVE".equals(selected.reservationStatus())
                && "NOT_SCHEDULED".equals(selected.deliveryState());
        releaseBtn.setDisable(!canRelease);
    }

    private void releaseSelected() {
        AllocationReservationView selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Release Reservation");
        confirm.setHeaderText(null);
        confirm.setContentText("Release Allocation #" + selected.allocationId()
                + " for Request #" + selected.requestId() + "?");
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }
        try {
            allocations.releaseAllocation(account, selected.allocationId());
            refresh();
            statusLabel.setText("Allocation #" + selected.allocationId() + " released.");
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private static String expiryAlert(AllocationReservationView row) {
        if (!"ACTIVE".equals(row.reservationStatus())) {
            return "-";
        }
        if (row.expiryDate() == null || row.expiryDate().isBlank()) {
            return "No expiry";
        }
        try {
            LocalDate expiry = LocalDate.parse(row.expiryDate().trim());
            LocalDate today = LocalDate.now();
            if (expiry.isBefore(today)) {
                return "EXPIRED (" + row.expiryDate() + ")";
            }
            long days = ChronoUnit.DAYS.between(today, expiry);
            if (days <= EXPIRING_SOON_DAYS) {
                return "EXPIRING SOON (" + days + "d)";
            }
            return "OK";
        } catch (DateTimeParseException e) {
            return row.expiryDate();
        }
    }
}
