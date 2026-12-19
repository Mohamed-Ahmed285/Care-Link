package com.example.carelink.ui;

import com.example.carelink.dao.DispatchDAO;
import com.example.carelink.model.Account;
import com.example.carelink.model.AllocationReservationView;
import com.example.carelink.model.Delivery;
import com.example.carelink.model.DeliveryAction;
import com.example.carelink.model.DispatchLogRow;
import com.example.carelink.model.PartnerOrganization;
import com.example.carelink.model.ReliefEvent;
import com.example.carelink.model.Volunteer;
import com.example.carelink.service.AllocationService;
import com.example.carelink.service.AvailabilityService;
import com.example.carelink.service.CancelDispatch;
import com.example.carelink.service.ConfirmHandoff;
import com.example.carelink.service.DeliveryService;
import com.example.carelink.service.DispatchCommandExecutor;
import com.example.carelink.service.DispatchService;
import com.example.carelink.service.PartnerInbox;
import com.example.carelink.service.PartnerService;
import com.example.carelink.service.PermissionService;
import com.example.carelink.service.RequestStatusView;
import com.example.carelink.service.RetryDispatch;
import com.example.carelink.service.SchedulePickup;
import com.example.carelink.service.ShortageAlertPanel;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Dispatch workspace exercising the GoF Command pattern (schedule, handoff, cancel, retry)
 * and displaying live updates from all GoF Observer listeners (PartnerInbox, RequestStatusView, ShortageAlertPanel).
 */
public class DeliveriesPage {

    private record SchedulableAllocation(int allocationId, int requestId, String requesterName,
                                         String summary, int totalUnits) {
        @Override
        public String toString() {
            return "Alloc #" + allocationId + " · Req #" + requestId + " (" + requesterName
                    + ") — " + totalUnits + " unit(s) [" + summary + "]";
        }
    }

    private record PartnerFilterOption(Integer partnerId, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record ShortageDisplayRow(int alertId, String source, String details, String time) {
    }

    private final Account account;
    private final DeliveryService deliveryService;
    private final DispatchService dispatchService;
    private final DispatchCommandExecutor executor;
    private final AvailabilityService availabilityService;
    private final AllocationService allocationService;
    private final PartnerService partnerService;
    private final PartnerInbox partnerInbox;
    private final RequestStatusView requestStatusView;
    private final ShortageAlertPanel shortageAlertPanel;

    private final TableView<Delivery> table = new TableView<>();
    private final TableView<DispatchLogRow> historyTable = new TableView<>();
    private final TableView<DispatchDAO.PartnerNotificationRow> partnerInboxTable = new TableView<>();
    private final TableView<RequestStatusView.StatusEntry> requestStatusTable = new TableView<>();
    private final TableView<ShortageDisplayRow> shortageAlertsTable = new TableView<>();
    private final ComboBox<PartnerFilterOption> partnerFilterBox = new ComboBox<>();
    private final Label shortageSummaryLabel = new Label();
    private final Label status = new Label();

    private Map<Integer, String> volunteerNamesByDelivery = Map.of();
    private Map<Integer, String> allocationStatusByDelivery = Map.of();

    private Button pickupBtn;
    private Button handoffBtn;
    private Button failBtn;
    private Button retryBtn;
    private Button cancelBtn;

    public DeliveriesPage(Account account, DeliveryService deliveryService,
                          DispatchService dispatchService, DispatchCommandExecutor executor,
                          AvailabilityService availabilityService, AllocationService allocationService,
                          PartnerService partnerService, PartnerInbox partnerInbox,
                          RequestStatusView requestStatusView, ShortageAlertPanel shortageAlertPanel) {
        this.account = account;
        this.deliveryService = deliveryService;
        this.dispatchService = dispatchService;
        this.executor = executor;
        this.availabilityService = availabilityService;
        this.allocationService = allocationService;
        this.partnerService = partnerService;
        this.partnerInbox = partnerInbox;
        this.requestStatusView = requestStatusView;
        this.shortageAlertPanel = shortageAlertPanel;
    }

    public Node build() {
        table.getColumns().setAll(
                UiKit.column("Delivery #", 80, d -> String.valueOf(d.getDeliveryId())),
                UiKit.column("Allocation #", 85, d -> String.valueOf(d.getAllocationId())),
                UiKit.column("Volunteer", 135, d -> volunteerNamesByDelivery.getOrDefault(d.getDeliveryId(), "-")),
                UiKit.column("State", 105, this::displayState),
                UiKit.column("Scheduled", 135, d -> d.getScheduledAt() == null ? "-" : d.getScheduledAt()),
                UiKit.column("Picked Up", 135, d -> d.getPickedUpAt() == null ? "-" : d.getPickedUpAt()),
                UiKit.column("Handed Off", 135, d -> d.getHandedOffAt() == null ? "-" : d.getHandedOffAt()),
                UiKit.wrappedColumn("Failure", 160, d -> d.getFailureReason() == null ? "-" : d.getFailureReason()));
        table.setPlaceholder(new Label("No deliveries scheduled yet. Click 'Schedule pickup & assign volunteer' to start."));
        table.setPrefHeight(240);
        UiKit.fit(table);

        Button scheduleBtn = UiKit.primary("Schedule pickup & assign volunteer");
        pickupBtn = UiKit.primary("Confirm pickup");
        handoffBtn = UiKit.primary("Confirm handoff");
        failBtn = UiKit.secondary("Record failure");
        retryBtn = UiKit.secondary("Retry dispatch");
        cancelBtn = UiKit.secondary("Cancel dispatch");
        Button refreshBtn = UiKit.secondary("Refresh");

        scheduleBtn.setOnAction(e -> openScheduleDialog());
        pickupBtn.setOnAction(e -> runPickup());
        handoffBtn.setOnAction(e -> runHandoff());
        failBtn.setOnAction(e -> runFail());
        retryBtn.setOnAction(e -> runRetry());
        cancelBtn.setOnAction(e -> runCancel());
        refreshBtn.setOnAction(e -> refresh());

        table.getSelectionModel().selectedItemProperty().addListener((obs, oldValue, delivery) ->
                updateActionButtons(delivery));
        updateActionButtons(null);

        status.setWrapText(true);
        status.setStyle("-fx-text-fill: " + UiKit.NAVY + "; -fx-font-weight: bold;");

        FlowPane actions = new FlowPane(8, 8,
                scheduleBtn, pickupBtn, handoffBtn, failBtn, retryBtn, cancelBtn, refreshBtn);
        actions.setPrefWrapLength(880);

        TabPane tabs = buildBottomTabs();
        refresh();

        return UiKit.page("DISPATCH & OBSERVERS", "Deliveries, Dispatch & Notifications",
                "Assign available volunteers, run audited dispatch commands, and monitor live partner inbox, request status, and shortage alerts.",
                UiKit.card("Delivery lifecycle & commands", table, actions, status),
                tabs);
    }

    private TabPane buildBottomTabs() {
        historyTable.getColumns().setAll(
                UiKit.column("Action #", 70, r -> String.valueOf(r.dispatchActionId())),
                UiKit.column("Delivery #", 80, r -> String.valueOf(r.deliveryId())),
                UiKit.column("Command", 145, DispatchLogRow::commandName),
                UiKit.column("By", 130, DispatchLogRow::executedByName),
                UiKit.column("Result", 75, DispatchLogRow::result),
                UiKit.wrappedColumn("Details", 230, DispatchLogRow::details),
                UiKit.column("Time", 140, DispatchLogRow::executedAt));
        historyTable.setPlaceholder(new Label("No dispatch commands recorded yet."));
        historyTable.setPrefHeight(220);
        UiKit.fit(historyTable);

        partnerInboxTable.getColumns().setAll(
                UiKit.column("Notif #", 65, n -> String.valueOf(n.notificationId())),
                UiKit.column("Partner", 160, DispatchDAO.PartnerNotificationRow::partnerName),
                UiKit.column("Type", 135, DispatchDAO.PartnerNotificationRow::notificationType),
                UiKit.wrappedColumn("Message", 330, DispatchDAO.PartnerNotificationRow::message),
                UiKit.column("Time", 145, DispatchDAO.PartnerNotificationRow::createdAt));
        partnerInboxTable.setPlaceholder(new Label("No partner notifications yet. Approve/reject a partner request or confirm a handoff."));
        partnerInboxTable.setPrefHeight(200);
        UiKit.fit(partnerInboxTable);

        partnerFilterBox.setOnAction(e -> refreshPartnerInbox());
        HBox inboxToolbar = new HBox(10, new Label("Filter partner:"), partnerFilterBox);
        inboxToolbar.setAlignment(Pos.CENTER_LEFT);

        requestStatusTable.getColumns().setAll(
                UiKit.column("Request #", 85, r -> "#" + r.requestId()),
                UiKit.column("Latest Status", 170, RequestStatusView.StatusEntry::status),
                UiKit.wrappedColumn("Details", 360, RequestStatusView.StatusEntry::details),
                UiKit.column("Updated At", 155, RequestStatusView.StatusEntry::updatedAt));
        requestStatusTable.setPlaceholder(new Label("No live request status events received yet in this session."));
        requestStatusTable.setPrefHeight(220);
        UiKit.fit(requestStatusTable);

        shortageSummaryLabel.setStyle("-fx-font-weight: bold; -fx-text-fill: " + UiKit.NAVY + ";");
        shortageAlertsTable.getColumns().setAll(
                UiKit.column("Alert #", 75, s -> String.valueOf(s.alertId())),
                UiKit.column("Source", 130, ShortageDisplayRow::source),
                UiKit.wrappedColumn("Shortage Details", 430, ShortageDisplayRow::details),
                UiKit.column("Time", 150, ShortageDisplayRow::time));
        shortageAlertsTable.setPlaceholder(new Label("No shortage alerts. Apply an allocation plan with unmet demand to trigger one."));
        shortageAlertsTable.setPrefHeight(200);
        UiKit.fit(shortageAlertsTable);

        Tab historyTab = new Tab("Dispatch History",
                UiKit.card("Audited dispatch commands", historyTable));
        Tab inboxTab = new Tab("Partner Inbox (Observer)",
                UiKit.card("Partner notifications", inboxToolbar, partnerInboxTable));
        Tab statusTab = new Tab("Request Status View (Observer)",
                UiKit.card("Live request & delivery status updates", requestStatusTable));
        Tab shortageTab = new Tab("Shortage Alerts (Observer)",
                UiKit.card("Coordinator shortage alerts", shortageSummaryLabel, shortageAlertsTable));

        for (Tab tab : new Tab[]{historyTab, inboxTab, statusTab, shortageTab}) {
            tab.setClosable(false);
        }
        return new TabPane(historyTab, inboxTab, statusTab, shortageTab);
    }

    private String displayState(Delivery delivery) {
        if ("CANCELLED".equals(allocationStatusByDelivery.get(delivery.getDeliveryId()))) {
            return "CANCELLED";
        }
        return delivery.getStateCode();
    }

    private void updateActionButtons(Delivery delivery) {
        boolean selected = delivery != null;
        boolean cancelled = selected
                && "CANCELLED".equals(allocationStatusByDelivery.get(delivery.getDeliveryId()));
        pickupBtn.setDisable(!selected || cancelled || !delivery.canPerform(DeliveryAction.PICK_UP));
        handoffBtn.setDisable(!selected || cancelled || !delivery.canPerform(DeliveryAction.HAND_OFF));
        failBtn.setDisable(!selected || cancelled || !delivery.canPerform(DeliveryAction.FAIL));
        retryBtn.setDisable(!selected || cancelled || !delivery.canPerform(DeliveryAction.RETRY));
        cancelBtn.setDisable(!selected || cancelled || !delivery.canPerform(DeliveryAction.CANCEL)
                || delivery.hasBeenPickedUp());
    }

    private void refresh() {
        Delivery selected = table.getSelectionModel().getSelectedItem();
        Integer selectedId = selected == null ? null : selected.getDeliveryId();
        try {
            volunteerNamesByDelivery = dispatchService.getAssignedVolunteerNames(account);
            allocationStatusByDelivery = dispatchService.getAllocationStatusesByDelivery(account);
            List<Delivery> deliveries = deliveryService.listAll(account);
            table.getItems().setAll(deliveries);
            table.refresh();
            if (selectedId != null) {
                deliveries.stream()
                        .filter(d -> d.getDeliveryId() == selectedId)
                        .findFirst()
                        .ifPresent(table.getSelectionModel()::select);
            }
            updateActionButtons(table.getSelectionModel().getSelectedItem());

            historyTable.getItems().setAll(dispatchService.getDispatchHistory(account));
            reloadPartnerFilterOptions();
            refreshPartnerInbox();
            requestStatusTable.getItems().setAll(requestStatusView.getEntries());
            refreshShortageAlerts();
            status.setText("Deliveries, dispatch history, and observer panels refreshed.");
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void reloadPartnerFilterOptions() throws SQLException {
        PartnerFilterOption current = partnerFilterBox.getValue();
        Integer keepId = current == null ? null : current.partnerId();

        List<PartnerFilterOption> options = new ArrayList<>();
        options.add(new PartnerFilterOption(null, "All Partners"));
        if (PermissionService.isCoordinator(account)) {
            for (PartnerOrganization partner : partnerService.getAllPartners(account)) {
                options.add(new PartnerFilterOption(partner.getPartnerId(), partner.getPartnerName()));
            }
        } else {
            Map<Integer, String> seen = new LinkedHashMap<>();
            for (DispatchDAO.PartnerNotificationRow row : partnerInbox.getPartnerNotificationRows(null)) {
                seen.putIfAbsent(row.partnerId(), row.partnerName());
            }
            for (Map.Entry<Integer, String> entry : seen.entrySet()) {
                options.add(new PartnerFilterOption(entry.getKey(), entry.getValue()));
            }
        }

        partnerFilterBox.setItems(FXCollections.observableArrayList(options));
        PartnerFilterOption match = options.stream()
                .filter(o -> keepId == null ? o.partnerId() == null : keepId.equals(o.partnerId()))
                .findFirst()
                .orElse(options.get(0));
        partnerFilterBox.setValue(match);
    }

    private void refreshPartnerInbox() {
        try {
            PartnerFilterOption filter = partnerFilterBox.getValue();
            Integer partnerId = filter == null ? null : filter.partnerId();
            partnerInboxTable.getItems().setAll(partnerInbox.getPartnerNotificationRows(partnerId));
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void refreshShortageAlerts() throws SQLException {
        List<ReliefEvent> liveEvents = shortageAlertPanel.getShortages();
        List<DispatchDAO.OpenShortageRow> openDbRows = dispatchService.listOpenShortageDetails(account);

        Map<Integer, ShortageDisplayRow> merged = new LinkedHashMap<>();
        for (ReliefEvent event : liveEvents) {
            merged.put(event.aggregateId(), new ShortageDisplayRow(
                    event.aggregateId(),
                    "LIVE OBSERVER",
                    event.eventPayload() == null ? "Shortage detected" : event.eventPayload(),
                    event.createdAt() == null ? "" : event.createdAt()));
        }
        for (DispatchDAO.OpenShortageRow row : openDbRows) {
            String readable = String.format("Req #%d (%s) · %s — requested %d, available %d, short %d",
                    row.requestId(), row.requesterName(), row.itemName(),
                    row.requestedQuantity(), row.availableQuantity(), row.shortageQuantity());
            if (merged.containsKey(row.alertId())) {
                ShortageDisplayRow existing = merged.get(row.alertId());
                merged.put(row.alertId(), new ShortageDisplayRow(
                        row.alertId(), "LIVE OBSERVER", readable,
                        existing.time().isBlank() ? row.createdAt() : existing.time()));
            } else {
                merged.put(row.alertId(), new ShortageDisplayRow(
                        row.alertId(), "OPEN ALERT", readable, row.createdAt()));
            }
        }

        shortageAlertsTable.getItems().setAll(merged.values());
        shortageSummaryLabel.setText(String.format(
                "Live Observer shortage events (this session): %d   |   Open shortage alerts in DB: %d",
                liveEvents.size(), openDbRows.size()));
    }

    private void openScheduleDialog() {
        try {
            List<SchedulableAllocation> unscheduled = loadUnscheduledAllocations();
            if (unscheduled.isEmpty()) {
                UiKit.info("Schedule Pickup",
                        "There are no unscheduled RESERVED allocations. Apply an allocation plan on the Requests page first.");
                return;
            }

            ComboBox<SchedulableAllocation> allocationBox = new ComboBox<>(
                    FXCollections.observableArrayList(unscheduled));
            allocationBox.setMaxWidth(Double.MAX_VALUE);
            allocationBox.getSelectionModel().selectFirst();

            Optional<DispatchDAO.TimeWindow> nextWindow = dispatchService.findNextAvailableSlotWindow(account);
            String defaultFrom = nextWindow.map(DispatchDAO.TimeWindow::startTime)
                    .orElse(LocalDate.now().plusDays(1) + " 09:00");
            String defaultTo = nextWindow.map(DispatchDAO.TimeWindow::endTime)
                    .orElse(LocalDate.now().plusDays(1) + " 11:00");

            TextField fromField = new TextField(defaultFrom);
            fromField.setPromptText("yyyy-MM-dd HH:mm");
            TextField toField = new TextField(defaultTo);
            toField.setPromptText("yyyy-MM-dd HH:mm");

            ComboBox<Volunteer> volunteerBox = new ComboBox<>();
            volunteerBox.setMaxWidth(Double.MAX_VALUE);
            volunteerBox.setPromptText("Select an available volunteer");
            volunteerBox.setConverter(new StringConverter<>() {
                @Override
                public String toString(Volunteer v) {
                    if (v == null) return "";
                    return (v.getFullName() == null ? "Volunteer" : v.getFullName())
                            + " (#" + v.getVolunteerId() + ")";
                }

                @Override
                public Volunteer fromString(String string) {
                    return null;
                }
            });

            Label availabilityHint = new Label();
            availabilityHint.setWrapText(true);
            availabilityHint.setStyle("-fx-font-size: 12px; -fx-text-fill: " + UiKit.MUTED + ";");

            Runnable lookupVolunteers = () -> {
                try {
                    List<Volunteer> available = availabilityService.findAvailableVolunteers(
                            account, fromField.getText().trim(), toField.getText().trim());
                    volunteerBox.setItems(FXCollections.observableArrayList(available));
                    if (!available.isEmpty()) {
                        volunteerBox.getSelectionModel().selectFirst();
                        availabilityHint.setText(available.size() + " available volunteer(s) found for this time window.");
                    } else {
                        volunteerBox.setValue(null);
                        availabilityHint.setText("No available volunteers cover this window. Adjust times or add availability on Volunteers page.");
                    }
                } catch (SQLException | RuntimeException ex) {
                    volunteerBox.getItems().clear();
                    volunteerBox.setValue(null);
                    availabilityHint.setText(ex.getMessage());
                }
            };

            Button findBtn = UiKit.secondary("Find available volunteers");
            findBtn.setOnAction(e -> lookupVolunteers.run());
            lookupVolunteers.run();

            VBox form = new VBox(10,
                    new VBox(4, UiKit.fieldLabel("Reserved allocation (not yet scheduled)"), allocationBox),
                    new HBox(10,
                            new VBox(4, UiKit.fieldLabel("Pickup start (yyyy-MM-dd HH:mm)"), fromField),
                            new VBox(4, UiKit.fieldLabel("Pickup end (yyyy-MM-dd HH:mm)"), toField)),
                    findBtn,
                    new VBox(4, UiKit.fieldLabel("Available volunteer"), volunteerBox),
                    availabilityHint);
            form.setPrefWidth(520);

            Dialog<ButtonType> dialog = new Dialog<>();
            dialog.setTitle("Schedule Pickup & Assign Volunteer");
            dialog.getDialogPane().setContent(form);
            dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

            Node okButton = dialog.getDialogPane().lookupButton(ButtonType.OK);
            ((Button) okButton).setText("Schedule Pickup");
            okButton.addEventFilter(ActionEvent.ACTION, event -> {
                try {
                    SchedulableAllocation selectedAlloc = allocationBox.getValue();
                    Volunteer selectedVolunteer = volunteerBox.getValue();
                    if (selectedAlloc == null) {
                        throw new IllegalArgumentException("Select a reserved allocation.");
                    }
                    if (selectedVolunteer == null) {
                        throw new IllegalArgumentException("Select an available volunteer for the pickup window.");
                    }
                    Delivery created = (Delivery) executor.execute(account, new SchedulePickup(
                            dispatchService,
                            selectedAlloc.allocationId(),
                            selectedVolunteer.getVolunteerId(),
                            fromField.getText().trim(),
                            toField.getText().trim()));
                    status.setText("Delivery #" + created.getDeliveryId() + " scheduled for Allocation #"
                            + selectedAlloc.allocationId() + " with " + selectedVolunteer.getFullName() + ".");
                } catch (SQLException | RuntimeException ex) {
                    event.consume();
                    UiKit.error(ex);
                }
            });

            if (dialog.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK) {
                refresh();
            }
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private List<SchedulableAllocation> loadUnscheduledAllocations() throws SQLException {
        List<AllocationReservationView> rows = allocationService.getAppliedAllocations(account);
        Map<Integer, List<AllocationReservationView>> byAllocation = new LinkedHashMap<>();
        for (AllocationReservationView row : rows) {
            if ("ACTIVE".equals(row.reservationStatus()) && "NOT_SCHEDULED".equals(row.deliveryState())) {
                byAllocation.computeIfAbsent(row.allocationId(), ignored -> new ArrayList<>()).add(row);
            }
        }
        List<SchedulableAllocation> result = new ArrayList<>();
        for (Map.Entry<Integer, List<AllocationReservationView>> entry : byAllocation.entrySet()) {
            List<AllocationReservationView> group = entry.getValue();
            AllocationReservationView first = group.get(0);
            int totalUnits = group.stream().mapToInt(AllocationReservationView::allocatedQuantity).sum();
            Set<String> items = new LinkedHashSet<>();
            for (AllocationReservationView row : group) {
                items.add(row.itemName());
            }
            result.add(new SchedulableAllocation(
                    first.allocationId(),
                    first.requestId(),
                    first.requesterName(),
                    String.join(", ", items),
                    totalUnits));
        }
        return result;
    }

    private void runPickup() {
        Delivery delivery = table.getSelectionModel().getSelectedItem();
        if (delivery == null) return;
        boolean alreadyPickedUp = delivery.hasBeenPickedUp();
        try {
            dispatchService.pickUp(account, delivery.getDeliveryId());
            refresh();
            status.setText(alreadyPickedUp
                    ? "Delivery #" + delivery.getDeliveryId() + " picked up again after retry (stock not deducted twice)."
                    : "Delivery #" + delivery.getDeliveryId() + " picked up and reserved stock consumed.");
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void runHandoff() {
        Delivery delivery = table.getSelectionModel().getSelectedItem();
        if (delivery == null) return;
        try {
            executor.execute(account, new ConfirmHandoff(dispatchService, delivery.getDeliveryId()));
            refresh();
            status.setText("Handoff confirmed for Delivery #" + delivery.getDeliveryId()
                    + ". Partner Inbox and Request Status View updated.");
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void runFail() {
        Delivery delivery = table.getSelectionModel().getSelectedItem();
        if (delivery == null) return;
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Record Delivery Failure");
        dialog.setHeaderText("Delivery #" + delivery.getDeliveryId());
        dialog.setContentText("Failure reason:");
        String reason = dialog.showAndWait().orElse(null);
        if (reason == null) return;
        try {
            dispatchService.fail(account, delivery.getDeliveryId(), reason);
            refresh();
            status.setText("Delivery #" + delivery.getDeliveryId() + " marked FAILED.");
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void runCancel() {
        Delivery delivery = table.getSelectionModel().getSelectedItem();
        if (delivery == null) return;
        TextInputDialog dialog = new TextInputDialog("Coordinator cancelled");
        dialog.setTitle("Cancel dispatch");
        dialog.setHeaderText("Enter a cancellation reason");
        String reason = dialog.showAndWait().orElse(null);
        if (reason == null) return;
        try {
            executor.execute(account, new CancelDispatch(dispatchService, delivery.getDeliveryId(), reason));
            refresh();
            status.setText("Dispatch #" + delivery.getDeliveryId() + " cancelled and audited.");
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void runRetry() {
        Delivery delivery = table.getSelectionModel().getSelectedItem();
        if (delivery == null) return;
        try {
            executor.execute(account, new RetryDispatch(dispatchService, delivery.getDeliveryId()));
            refresh();
            status.setText("Dispatch #" + delivery.getDeliveryId() + " retried and audited.");
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }
}
