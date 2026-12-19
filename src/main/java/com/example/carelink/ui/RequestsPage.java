package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.AidKit;
import com.example.carelink.model.AllocationPlan;
import com.example.carelink.model.AllocationReservationView;
import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.Delivery;
import com.example.carelink.model.DeliveryAction;
import com.example.carelink.model.PartnerOrganization;
import com.example.carelink.model.Permission;
import com.example.carelink.model.RequestKitLine;
import com.example.carelink.model.RequestLine;
import com.example.carelink.model.RequestType;
import com.example.carelink.model.SupplyItem;
import com.example.carelink.service.AllocationPolicy;
import com.example.carelink.service.AllocationService;
import com.example.carelink.service.AssistanceRequestService;
import com.example.carelink.service.DeliveryService;
import com.example.carelink.service.FairShareAllocation;
import com.example.carelink.service.FifoAllocation;
import com.example.carelink.service.PermissionService;
import com.example.carelink.service.UrgencyFirstAllocation;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Separator;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Coordinator workspace for request review, policy allocation previews, and reserved lot tracking. */
public class RequestsPage {

    private final Account account;
    private final AssistanceRequestService requests;
    private final AllocationService allocations;
    private final DeliveryService deliveries;
    private final PermissionService permissions;

    private final TableView<AssistanceRequest> reviewTable = new TableView<>();
    private final TableView<AllocationCandidateRow> readyTable = new TableView<>();
    private final TableView<AllocationPlan.Line> previewLinesTable = new TableView<>();
    private final TableView<AllocationPlan.UnmetNeed> unmetTable = new TableView<>();
    private final TableView<AllocationReservationView> reservedTable = new TableView<>();
    private final TableView<GroupedReservedRequestRow> groupedReservedTable = new TableView<>();
    private final TableView<AllocationReservationView> groupedLotDetailTable = new TableView<>();
    private final CheckBox groupByRequestCheck = new CheckBox("Group by request");

    private final ComboBox<AllocationPolicy> policySelector = new ComboBox<>();
    private final Button applyButton = UiKit.primary("Apply plan");
    private final Label reviewDetails = new Label("Select a request to see its details.");
    private final Label readyDetails = new Label("Select an approved request to see delivery & partner details.");
    private final Label previewSummary = new Label("Select an allocation policy and click Preview selected policy.");
    private final Label reservedSummary = new Label("No applied allocation plans yet.");
    private final Label groupedDetailHeader = new Label("Select a request above to inspect its individual lot reservations.");
    private final Label inspectorTitle = new Label("No allocation selected");
    private final Label inspectorMeta = new Label("Select a reserved allocation row above to inspect progress and take action.");
    private final Label statusPill = new Label();
    private final HBox stepperBar = new HBox(8);
    private final VBox calloutBox = new VBox();
    private final Separator actionSeparator = new Separator();
    private final HBox primaryActionsBox = new HBox(8);
    private final HBox secondaryActionsBox = new HBox(8);
    private final HBox actionBar = new HBox(10);
    private final Label status = new Label();

    private final ToggleButton reviewTabBtn = tabButton("Pending & Review (0)");
    private final ToggleButton allocateTabBtn = tabButton("Approved & Allocation (0)");
    private final ToggleButton reservedTabBtn = tabButton("Planned & Reserved (0)");

    private final Map<Integer, Delivery> deliveriesByAllocation = new LinkedHashMap<>();
    private Map<Integer, List<RequestKitLine>> kitsByRequest = Map.of();
    private boolean canReview;
    private boolean canDispatch;
    private AllocationPlan previewedPlan;
    private AllocationPolicy previewedPolicy;

    public RequestsPage(Account account, AssistanceRequestService requests,
                        AllocationService allocations, DeliveryService deliveries,
                        PermissionService permissions) {
        this.account = account;
        this.requests = requests;
        this.allocations = allocations;
        this.deliveries = deliveries;
        this.permissions = permissions;
    }

    public Node build() {
        VBox body = new VBox(14);
        status.setWrapText(true);
        status.setStyle("-fx-text-fill: " + UiKit.NAVY + "; -fx-font-weight: bold;");

        try {
            boolean canIntake = permissions.hasPermission(account, Permission.INTAKE);
            canReview = permissions.hasPermission(account, Permission.REVIEW);
            canDispatch = permissions.hasPermission(account, Permission.DISPATCH);

            HBox actions = new HBox(8);
            actions.setAlignment(Pos.CENTER_RIGHT);
            if (canReview) {
                Button refreshBtn = UiKit.secondary("Refresh");
                refreshBtn.setOnAction(event -> refreshQuietly());
                actions.getChildren().add(refreshBtn);
            }
            if (canIntake) {
                Button submit = UiKit.primary("New request");
                submit.setOnAction(event -> openIntake());
                actions.getChildren().add(submit);
            }

            if (canReview) {
                body.getChildren().add(buildReviewWorkspace(actions));
                refresh();
            } else if (canIntake) {
                actions.setAlignment(Pos.CENTER_LEFT);
                body.getChildren().add(actions);
            } else {
                body.getChildren().add(UiKit.card("Access",
                        new Label("You do not have permission to submit or review assistance requests.")));
            }
        } catch (SQLException ex) {
            status.setText(ex.getMessage());
        }

        body.getChildren().add(status);
        return UiKit.page("COORDINATION", "Assistance Requests & Allocation",
                "Review incoming requests, compare allocation policies on approved demand, and track reserved lots.",
                body);
    }

    private Node buildReviewWorkspace(HBox rightActions) {
        Node reviewPanel = buildPendingReviewPanel();
        Node allocationPanel = buildAllocationPanel();
        Node reservedPanel = buildReservedPanel();

        ToggleGroup tabGroup = new ToggleGroup();
        reviewTabBtn.setToggleGroup(tabGroup);
        allocateTabBtn.setToggleGroup(tabGroup);
        reservedTabBtn.setToggleGroup(tabGroup);

        HBox tabs = new HBox(4, reviewTabBtn, allocateTabBtn, reservedTabBtn);
        tabs.setAlignment(Pos.BOTTOM_LEFT);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        rightActions.setPadding(new Insets(0, 0, 6, 0));

        HBox tabBar = new HBox(12, tabs, spacer, rightActions);
        tabBar.getStyleClass().add("workspace-tab-bar");
        tabBar.setAlignment(Pos.BOTTOM_LEFT);

        VBox panelContainer = new VBox(12);
        Map<ToggleButton, Node> panels = Map.of(
                reviewTabBtn, reviewPanel,
                allocateTabBtn, allocationPanel,
                reservedTabBtn, reservedPanel
        );

        tabGroup.selectedToggleProperty().addListener((obs, oldToggle, newToggle) -> {
            if (newToggle == null) {
                if (oldToggle != null) {
                    oldToggle.setSelected(true);
                }
                return;
            }
            Node selectedPanel = panels.get(newToggle);
            if (selectedPanel != null) {
                panelContainer.getChildren().setAll(selectedPanel);
            }
        });

        reviewTabBtn.setSelected(true);
        return new VBox(12, tabBar, panelContainer);
    }

    private static ToggleButton tabButton(String text) {
        ToggleButton button = new ToggleButton(text);
        button.getStyleClass().add("workspace-tab");
        return button;
    }

    private Node buildPendingReviewPanel() {
        reviewTable.getColumns().setAll(
                UiKit.column("Req #", 55, r -> String.valueOf(r.id())),
                UiKit.column("Requester", 150, AssistanceRequest::requester),
                UiKit.column("Partner", 135, r -> r.partnerName() == null ? "Direct" : r.partnerName()),
                UiKit.column("Type", 85, r -> r.type().name()),
                UiKit.column("Urgency", 70, r -> String.valueOf(r.urgency())),
                UiKit.wrappedColumn("Items & Qty", 200, this::formatItemsSummary),
                UiKit.column("Status", 120, r -> r.status().name())
        );
        reviewTable.setPlaceholder(new Label("No pending or rejected requests awaiting review."));
        reviewTable.setPrefHeight(260);
        UiKit.fit(reviewTable);

        Button approve = UiKit.primary("Verify and approve");
        Button reject = UiKit.secondary("Reject");
        Button addItem = UiKit.secondary("Add request item");
        Button addKit = UiKit.secondary("Add aid kit");
        approve.setDisable(true);
        reject.setDisable(true);
        addItem.setDisable(true);
        addKit.setDisable(true);

        reviewDetails.setWrapText(true);
        reviewTable.getSelectionModel().selectedItemProperty().addListener((obs, old, request) -> {
            boolean reviewable = request != null && request.status().canReview();
            approve.setDisable(!reviewable);
            reject.setDisable(!reviewable);
            addItem.setDisable(!reviewable);
            addKit.setDisable(!reviewable);
            reviewDetails.setText(request == null ? "Select a request to see its details." : describe(request));
        });

        approve.setOnAction(event -> approve(reviewTable.getSelectionModel().getSelectedItem()));
        reject.setOnAction(event -> reject(reviewTable.getSelectionModel().getSelectedItem()));
        addItem.setOnAction(event -> addItem(reviewTable.getSelectionModel().getSelectedItem()));
        addKit.setOnAction(event -> addKit(reviewTable.getSelectionModel().getSelectedItem()));

        return UiKit.card("Requests awaiting verification & review",
                reviewTable,
                reviewDetails,
                new FlowPane(8, 8, approve, reject, addItem, addKit));
    }

    private Node buildAllocationPanel() {
        readyTable.getColumns().setAll(
                UiKit.column("Req #", 55, r -> String.valueOf(r.request().id())),
                UiKit.column("Requester", 135, r -> r.request().requester()),
                UiKit.column("Urgency", 65, r -> String.valueOf(r.request().urgency())),
                UiKit.wrappedColumn("Items (Req / Res / Left)", 235, AllocationCandidateRow::itemsBreakdown),
                UiKit.column("Requested", 80, r -> String.valueOf(r.requestedTotal())),
                UiKit.column("Reserved", 80, r -> String.valueOf(r.reservedTotal())),
                UiKit.column("Remaining", 80, r -> String.valueOf(r.remainingTotal())),
                UiKit.column("Status", 115, r -> r.request().status().name())
        );
        readyTable.setPlaceholder(new Label("All approved requests are already fully reserved."));
        readyTable.setPrefHeight(220);
        UiKit.fit(readyTable);

        readyDetails.setWrapText(true);
        readyTable.getSelectionModel().selectedItemProperty().addListener((obs, old, row) ->
                readyDetails.setText(row == null
                        ? "Select an approved request to see delivery & partner details."
                        : describe(row.request())));

        policySelector.getItems().setAll(
                new FifoAllocation(),
                new UrgencyFirstAllocation(),
                new FairShareAllocation());
        policySelector.setConverter(new StringConverter<>() {
            @Override
            public String toString(AllocationPolicy policy) {
                return policy == null ? "" : policy.name();
            }

            @Override
            public AllocationPolicy fromString(String value) {
                return null;
            }
        });
        policySelector.getSelectionModel().selectFirst();
        policySelector.valueProperty().addListener((obs, oldPolicy, newPolicy) -> clearPreview());

        Button previewBtn = UiKit.secondary("Preview selected policy");
        previewBtn.setOnAction(event -> preview());
        applyButton.setDisable(true);
        applyButton.setOnAction(event -> applyPreview());

        previewSummary.setWrapText(true);
        previewSummary.setStyle("-fx-text-fill: " + UiKit.NAVY + "; -fx-font-weight: bold;");

        previewLinesTable.getColumns().setAll(
                UiKit.column("Req #", 55, l -> String.valueOf(l.requestLine().requestId())),
                UiKit.column("Item", 150, l -> l.requestLine().itemName()),
                UiKit.column("Alloc Qty", 75, l -> String.valueOf(l.quantity())),
                UiKit.column("Lot #", 60, l -> String.valueOf(l.lotId())),
                UiKit.column("Lot Expiry", 100, l -> l.expiryDate() == null ? "No expiry" : l.expiryDate())
        );
        previewLinesTable.setPlaceholder(new Label("Run a policy preview to see lot assignments."));
        previewLinesTable.setPrefHeight(190);
        UiKit.fit(previewLinesTable);

        unmetTable.getColumns().setAll(
                UiKit.column("Req #", 55, u -> String.valueOf(u.requestLine().requestId())),
                UiKit.column("Item", 140, u -> u.requestLine().itemName()),
                UiKit.column("Unmet Qty", 80, u -> String.valueOf(u.quantity()))
        );
        unmetTable.setPlaceholder(new Label("No unmet demand in current preview."));
        unmetTable.setPrefHeight(190);
        UiKit.fit(unmetTable);

        VBox linesBox = new VBox(6, UiKit.fieldLabel("Planned lot allocations (FEFO)"), previewLinesTable);
        VBox unmetBox = new VBox(6, UiKit.fieldLabel("Unmet demand"), unmetTable);
        HBox.setHgrow(linesBox, Priority.ALWAYS);
        HBox.setHgrow(unmetBox, Priority.ALWAYS);
        linesBox.setPrefWidth(460);
        unmetBox.setPrefWidth(280);
        HBox previewTables = new HBox(12, linesBox, unmetBox);

        return new VBox(12,
                UiKit.card("Approved queue needing stock", readyTable, readyDetails),
                UiKit.card("Allocation policy preview & reservation",
                        new FlowPane(8, 8, new Label("Allocation policy"), policySelector, previewBtn, applyButton),
                        previewSummary,
                        previewTables));
    }

    private Node buildReservedPanel() {
        reservedSummary.setWrapText(true);
        reservedSummary.setStyle("-fx-text-fill: " + UiKit.NAVY + "; -fx-font-weight: bold;");
        groupedDetailHeader.setWrapText(true);
        groupedDetailHeader.setStyle("-fx-text-fill: " + UiKit.MUTED + "; -fx-font-weight: bold;");

        inspectorTitle.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: " + UiKit.NAVY + ";");
        inspectorMeta.setWrapText(true);
        inspectorMeta.setStyle("-fx-font-size: 12px; -fx-text-fill: " + UiKit.MUTED + ";");
        statusPill.getStyleClass().add("status-pill");
        stepperBar.setAlignment(Pos.CENTER_LEFT);
        stepperBar.setPadding(new Insets(4, 0, 2, 0));
        primaryActionsBox.setAlignment(Pos.CENTER_LEFT);
        secondaryActionsBox.setAlignment(Pos.CENTER_RIGHT);

        Region actionSpacer = new Region();
        HBox.setHgrow(actionSpacer, Priority.ALWAYS);
        actionBar.setAlignment(Pos.CENTER_LEFT);
        actionBar.getChildren().setAll(primaryActionsBox, actionSpacer, secondaryActionsBox);

        groupByRequestCheck.setSelected(true);

        groupedReservedTable.getColumns().setAll(
                UiKit.column("Req #", 55, r -> String.valueOf(r.requestId())),
                UiKit.column("Requester", 130, GroupedReservedRequestRow::requesterName),
                UiKit.column("Urgency", 65, r -> String.valueOf(r.urgency())),
                UiKit.column("Policies", 110, GroupedReservedRequestRow::policies),
                UiKit.wrappedColumn("Items & Lots Used", 275, GroupedReservedRequestRow::itemsSummary),
                UiKit.column("Requested", 75, r -> String.valueOf(r.totalRequested())),
                UiKit.column("Reserved", 75, r -> String.valueOf(r.totalReserved())),
                UiKit.column("Delivery", 110, GroupedReservedRequestRow::deliveryStates)
        );
        groupedReservedTable.setPlaceholder(new Label("No allocation plans have been applied yet."));
        groupedReservedTable.setPrefHeight(225);
        UiKit.fit(groupedReservedTable);

        configureLotReservationColumns(groupedLotDetailTable, false);
        groupedLotDetailTable.setPlaceholder(new Label("Select a request row above to view its lot breakdown."));
        groupedLotDetailTable.setPrefHeight(175);
        UiKit.fit(groupedLotDetailTable);

        groupedReservedTable.getSelectionModel().selectedItemProperty().addListener((obs, oldRow, selected) ->
                updateGroupedLotDetail(selected));
        groupedLotDetailTable.getSelectionModel().selectedItemProperty().addListener((obs, oldRow, selected) ->
                updateDeliveryControls());

        configureLotReservationColumns(reservedTable, true);
        reservedTable.setPlaceholder(new Label("No allocation plans have been applied yet."));
        reservedTable.setPrefHeight(340);
        UiKit.fit(reservedTable);
        reservedTable.getSelectionModel().selectedItemProperty().addListener((obs, oldRow, selected) ->
                updateDeliveryControls());

        VBox groupedView = new VBox(12,
                UiKit.card("Reserved plans grouped by request", groupedReservedTable),
                UiKit.card("Selected request — lot reservations", groupedDetailHeader, groupedLotDetailTable));
        VBox flatView = UiKit.card("All applied lot reservations", reservedTable);

        VBox viewContainer = new VBox(12);
        Runnable syncView = () -> {
            boolean grouped = groupByRequestCheck.isSelected();
            viewContainer.getChildren().setAll(grouped ? groupedView : flatView);
            reservedTabBtn.setText("Planned & Reserved (" + (grouped
                    ? groupedReservedTable.getItems().size()
                    : reservedTable.getItems().size()) + ")");
            updateDeliveryControls();
        };
        groupByRequestCheck.setOnAction(e -> syncView.run());
        syncView.run();

        HBox controls = new HBox(16, groupByRequestCheck, reservedSummary);
        controls.setAlignment(Pos.CENTER_LEFT);

        Region headerSpacer = new Region();
        HBox.setHgrow(headerSpacer, Priority.ALWAYS);
        VBox titleBlock = new VBox(2, inspectorTitle, inspectorMeta);
        HBox inspectorHeader = new HBox(12, titleBlock, headerSpacer, statusPill);
        inspectorHeader.setAlignment(Pos.CENTER_LEFT);

        VBox lifecycleCard = UiKit.card("Delivery lifecycle & actions",
                inspectorHeader, stepperBar, calloutBox, actionSeparator, actionBar);

        return new VBox(12, UiKit.card("Applied allocation plans", controls), viewContainer, lifecycleCard);
    }

    private void configureLotReservationColumns(TableView<AllocationReservationView> table, boolean includeRequestColumns) {
        List<javafx.scene.control.TableColumn<AllocationReservationView, String>> columns = new ArrayList<>();
        columns.add(UiKit.column("Alloc #", 60, r -> String.valueOf(r.allocationId())));
        if (includeRequestColumns) {
            columns.add(UiKit.column("Req #", 55, r -> String.valueOf(r.requestId())));
            columns.add(UiKit.column("Requester", 130, AllocationReservationView::requesterName));
        }
        columns.add(UiKit.column("Policy", 105, AllocationReservationView::policyName));
        columns.add(UiKit.column("Item", 120, AllocationReservationView::itemName));
        columns.add(UiKit.column("Req Qty", 65, r -> String.valueOf(r.requestedQuantity())));
        columns.add(UiKit.column("Reserved Qty", 85, r -> String.valueOf(r.allocatedQuantity())));
        columns.add(UiKit.column("Lot #", 55, r -> String.valueOf(r.lotId())));
        columns.add(UiKit.column("Expiry", 90, r -> r.expiryDate() == null ? "No expiry" : r.expiryDate()));
        columns.add(UiKit.column("Reservation", 90, AllocationReservationView::reservationStatus));
        columns.add(UiKit.column("Delivery", 110, AllocationReservationView::deliveryState));
        table.getColumns().setAll(columns);
    }

    private void updateGroupedLotDetail(GroupedReservedRequestRow selected) {
        if (selected == null) {
            groupedDetailHeader.setText("Select a request above to inspect its individual lot reservations.");
            groupedLotDetailTable.getItems().clear();
            updateDeliveryControls();
            return;
        }
        groupedDetailHeader.setText(String.format("Request #%d · %s — %d lot reservation(s)",
                selected.requestId(), selected.requesterName(), selected.lines().size()));
        groupedLotDetailTable.getItems().setAll(selected.lines());
        if (!selected.lines().isEmpty()) {
            groupedLotDetailTable.getSelectionModel().selectFirst();
        }
        updateDeliveryControls();
    }

    private void refresh() throws SQLException {
        AssistanceRequest selectedReview = reviewTable.getSelectionModel().getSelectedItem();
        AllocationCandidateRow selectedReady = readyTable.getSelectionModel().getSelectedItem();
        GroupedReservedRequestRow selectedGrouped = groupedReservedTable.getSelectionModel().getSelectedItem();
        AllocationReservationView priorReservation = selectedReservationRow();
        Integer selectedAllocationId = priorReservation == null ? null : priorReservation.allocationId();

        allocations.syncPendingKitDemand(account);
        List<AssistanceRequest> all = requests.getRequests(account);
        kitsByRequest = requests.getRequestKits(account);
        Map<Integer, Integer> committed = allocations.getCommittedQuantities(account);
        List<AllocationReservationView> applied = allocations.getAppliedAllocations(account);
        deliveriesByAllocation.clear();
        if (canDispatch) {
            for (Delivery delivery : deliveries.listAll(account)) {
                deliveriesByAllocation.put(delivery.getAllocationId(), delivery);
            }
        }

        List<AssistanceRequest> pendingOrRejected = new ArrayList<>();
        List<AllocationCandidateRow> readyForAllocation = new ArrayList<>();

        for (AssistanceRequest req : all) {
            if (req.status().canReview()) {
                pendingOrRejected.add(req);
            } else if (req.status() == AssistanceRequest.Status.APPROVED
                    || req.status() == AssistanceRequest.Status.PARTIALLY_FULFILLED) {
                AllocationCandidateRow candidate = AllocationCandidateRow.from(req, committed);
                if (candidate.remainingTotal() > 0) {
                    readyForAllocation.add(candidate);
                }
            }
        }

        List<GroupedReservedRequestRow> groupedApplied = GroupedReservedRequestRow.from(applied);

        reviewTable.getItems().setAll(pendingOrRejected);
        readyTable.getItems().setAll(readyForAllocation);
        reservedTable.getItems().setAll(applied);
        groupedReservedTable.getItems().setAll(groupedApplied);

        reviewTabBtn.setText("Pending & Review (" + pendingOrRejected.size() + ")");
        allocateTabBtn.setText("Approved & Allocation (" + readyForAllocation.size() + ")");
        reservedTabBtn.setText("Planned & Reserved (" + (groupByRequestCheck.isSelected()
                ? groupedApplied.size()
                : applied.size()) + ")");

        long activeLines = applied.stream().filter(r -> "ACTIVE".equals(r.reservationStatus())).count();
        int activeUnits = applied.stream()
                .filter(r -> "ACTIVE".equals(r.reservationStatus()))
                .mapToInt(AllocationReservationView::allocatedQuantity)
                .sum();
        reservedSummary.setText(applied.isEmpty()
                ? "No applied allocation plans yet."
                : String.format("%d request(s)  |  %d lot line(s)  |  %d active line(s) holding %d unit(s).",
                groupedApplied.size(), applied.size(), activeLines, activeUnits));

        if (selectedReview != null) {
            pendingOrRejected.stream().filter(r -> r.id() == selectedReview.id()).findFirst()
                    .ifPresent(reviewTable.getSelectionModel()::select);
        }
        if (selectedReady != null) {
            readyForAllocation.stream().filter(r -> r.request().id() == selectedReady.request().id()).findFirst()
                    .ifPresent(readyTable.getSelectionModel()::select);
        }
        if (selectedGrouped != null) {
            groupedReservedTable.getItems().stream()
                    .filter(r -> r.requestId() == selectedGrouped.requestId())
                    .findFirst()
                    .ifPresent(groupedReservedTable.getSelectionModel()::select);
        } else if (!groupedApplied.isEmpty()) {
            groupedReservedTable.getSelectionModel().selectFirst();
        } else {
            updateGroupedLotDetail(null);
        }
        if (selectedAllocationId != null) {
            groupedLotDetailTable.getItems().stream()
                    .filter(r -> r.allocationId() == selectedAllocationId)
                    .findFirst()
                    .ifPresent(groupedLotDetailTable.getSelectionModel()::select);
            reservedTable.getItems().stream()
                    .filter(r -> r.allocationId() == selectedAllocationId)
                    .findFirst()
                    .ifPresent(reservedTable.getSelectionModel()::select);
        } else if (!applied.isEmpty() && reservedTable.getSelectionModel().getSelectedItem() == null) {
            reservedTable.getSelectionModel().selectFirst();
        }
        updateDeliveryControls();
    }

    private void refreshQuietly() {
        try {
            clearPreview();
            refresh();
            status.setText("Requests and reservations refreshed.");
        } catch (SQLException ex) {
            UiKit.error(ex);
        }
    }

    private String formatItemsSummary(AssistanceRequest request) {
        if (request.lines().isEmpty()) {
            return "No catalog items";
        }
        return request.lines().stream()
                .map(line -> line.itemName() + " × " + line.quantity())
                .collect(Collectors.joining("\n"));
    }

    private String describe(AssistanceRequest request) {
        StringBuilder text = new StringBuilder("Partner: ")
                .append(request.partnerName() == null ? "Direct request" : request.partnerName())
                .append("\nAddress: ").append(request.address() == null ? "" : request.address());
        if (request.phone() != null && !request.phone().isBlank()) {
            text.append("\nPhone: ").append(request.phone());
        }
        if (request.refrigerated()) {
            text.append("\nRefrigeration required");
        }
        if (request.details() != null && !request.details().isBlank()) {
            text.append("\nNotes: ").append(request.details());
        }
        List<RequestKitLine> kits = kitsByRequest.getOrDefault(request.id(), List.of());
        if (!kits.isEmpty()) {
            String kitSummary = kits.stream()
                    .map(k -> k.kitName() + " × " + k.quantity())
                    .collect(Collectors.joining(", "));
            text.append("\nAid kits: ").append(kitSummary);
        }
        if (request.lines().isEmpty()) {
            text.append("\nNo catalog items linked.");
        }
        for (RequestLine line : request.lines()) {
            text.append("\n• ").append(line.itemName()).append(" × ").append(line.quantity());
        }
        if (request.rejectionReason() != null) {
            text.append("\nRejection reason: ").append(request.rejectionReason());
        }
        return text.toString();
    }

    private void approve(AssistanceRequest request) {
        try {
            AssistanceRequest reviewed = requests.verifyAndReview(account, request.id());
            status.setText(reviewed.rejectionReason() == null
                    ? "Request #" + request.id() + " approved and moved to Approved & Allocation."
                    : "Request #" + request.id() + " rejected: " + reviewed.rejectionReason());
            clearPreview();
            refresh();
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void reject(AssistanceRequest request) {
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Reject request #" + request.id());
        dialog.setHeaderText("Enter the rejection reason");
        Node confirm = dialog.getDialogPane().lookupButton(ButtonType.OK);
        confirm.addEventFilter(ActionEvent.ACTION, event -> {
            try {
                requests.reject(account, request.id(), dialog.getEditor().getText());
                status.setText("Request #" + request.id() + " rejected.");
            } catch (SQLException | RuntimeException ex) {
                event.consume();
                UiKit.error(ex);
            }
        });
        if (dialog.showAndWait().isPresent()) {
            try {
                refresh();
            } catch (SQLException ex) {
                UiKit.error(ex);
            }
        }
    }

    private void addItem(AssistanceRequest request) {
        try {
            ComboBox<SupplyItem> item = catalog();
            Spinner<Integer> count = quantity();
            Dialog<ButtonType> dialog = dialog("Add request item", new VBox(8, item, count));
            Node confirm = dialog.getDialogPane().lookupButton(ButtonType.OK);
            confirm.addEventFilter(ActionEvent.ACTION, event -> {
                try {
                    if (item.getValue() == null) {
                        throw new IllegalArgumentException("Select a supply item.");
                    }
                    requests.addItem(account, request.id(), item.getValue().getItemId(), readQuantity(count));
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

    private void addKit(AssistanceRequest request) {
        try {
            ComboBox<AidKit> kitBox = kitCatalog();
            Spinner<Integer> count = quantity();
            Dialog<ButtonType> dialog = dialog("Add aid kit to request #" + request.id(), new VBox(8, kitBox, count));
            Node confirm = dialog.getDialogPane().lookupButton(ButtonType.OK);
            confirm.addEventFilter(ActionEvent.ACTION, event -> {
                try {
                    if (kitBox.getValue() == null) {
                        throw new IllegalArgumentException("Select an aid kit.");
                    }
                    requests.addKit(account, request.id(), kitBox.getValue().getKitId(), readQuantity(count));
                    status.setText("Added aid kit to request #" + request.id() + ".");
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

    private void openIntake() {
        try {
            TextField requester = new TextField();
            requester.setPromptText("Requester name");
            TextField phone = new TextField();
            phone.setPromptText("Phone (optional)");
            TextField address = new TextField();
            address.setPromptText("Delivery address");
            ComboBox<PartnerOrganization> partner = new ComboBox<>(
                    FXCollections.observableArrayList(requests.getIntakePartners(account)));
            partner.setPromptText("Partner (optional)");
            partner.setConverter(new StringConverter<>() {
                @Override
                public String toString(PartnerOrganization value) {
                    return value == null ? "" : value.getPartnerName();
                }

                @Override
                public PartnerOrganization fromString(String value) {
                    return null;
                }
            });
            ComboBox<RequestType> type = new ComboBox<>(
                    FXCollections.observableArrayList(RequestType.values()));
            type.setValue(RequestType.FOOD);
            Spinner<Integer> urgency = new Spinner<>(1, 5, 3);
            CheckBox refrigerated = new CheckBox("Requires refrigeration");
            refrigerated.disableProperty().bind(type.valueProperty().isNotEqualTo(RequestType.FOOD));
            TextArea notes = new TextArea();
            notes.setPromptText("Request details");
            notes.setPrefRowCount(2);

            ComboBox<SupplyItem> item = catalog();
            Spinner<Integer> count = quantity();
            ComboBox<AidKit> kitBox = kitCatalog();
            Spinner<Integer> kitCount = quantity();
            List<IntakeEntry> entries = new ArrayList<>();
            ListView<String> summary = new ListView<>();
            summary.setPrefHeight(96);
            Button add = UiKit.secondary("Add item");
            Button addKitBtn = UiKit.secondary("Add kit");
            Button remove = UiKit.secondary("Remove selected");
            add.setOnAction(event -> {
                SupplyItem selected = item.getValue();
                if (selected == null || entries.stream().anyMatch(e ->
                        e.itemLine() != null && e.itemLine().itemId() == selected.getItemId())) {
                    UiKit.info("Request items", "Choose a catalog item that is not already on the request.");
                    return;
                }
                try {
                    int requested = readQuantity(count);
                    entries.add(new IntakeEntry(
                            new RequestLine(0, 0, selected.getItemId(), selected.getItemName(), requested),
                            null, null, 0));
                    summary.getItems().add(selected.getItemName() + " × " + requested);
                } catch (IllegalArgumentException ex) {
                    UiKit.error(ex);
                }
            });
            addKitBtn.setOnAction(event -> {
                AidKit selected = kitBox.getValue();
                if (selected == null || entries.stream().anyMatch(e ->
                        e.kitId() != null && e.kitId() == selected.getKitId())) {
                    UiKit.info("Request kits", "Choose an aid kit that is not already on the request.");
                    return;
                }
                try {
                    int requested = readQuantity(kitCount);
                    entries.add(new IntakeEntry(null, selected.getKitId(), selected.getKitName(), requested));
                    summary.getItems().add("[Kit] " + selected.getKitName() + " × " + requested);
                } catch (IllegalArgumentException ex) {
                    UiKit.error(ex);
                }
            });
            remove.setOnAction(event -> {
                int index = summary.getSelectionModel().getSelectedIndex();
                if (index >= 0) {
                    entries.remove(index);
                    summary.getItems().remove(index);
                }
            });
            VBox form = new VBox(8, requester, phone, address, partner, new HBox(8, new Label("Type"), type,
                    new Label("Urgency"), urgency), refrigerated, notes,
                    new HBox(8, item, count, add),
                    new HBox(8, kitBox, kitCount, addKitBtn),
                    summary, remove);
            Dialog<ButtonType> dialog = dialog("New assistance request", form);
            Node submit = dialog.getDialogPane().lookupButton(ButtonType.OK);
            ((Button) submit).setText("Submit request");
            submit.addEventFilter(ActionEvent.ACTION, event -> {
                try {
                    List<RequestLine> lines = new ArrayList<>();
                    Map<Integer, Integer> kitQuantities = new LinkedHashMap<>();
                    for (IntakeEntry entry : entries) {
                        if (entry.itemLine() != null) {
                            lines.add(entry.itemLine());
                        } else if (entry.kitId() != null) {
                            kitQuantities.merge(entry.kitId(), entry.kitQty(), Integer::sum);
                        }
                    }
                    Integer partnerId = partner.getValue() == null ? null : partner.getValue().getPartnerId();
                    int id = requests.submit(account, requester.getText(), phone.getText(), address.getText(),
                            partnerId, type.getValue(), urgency.getValue(),
                            type.getValue() == RequestType.FOOD && refrigerated.isSelected(),
                            notes.getText(), lines, kitQuantities);
                    status.setText("Request #" + id + " submitted for review.");
                } catch (SQLException | RuntimeException ex) {
                    event.consume();
                    UiKit.error(ex);
                }
            });
            if (dialog.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK
                    && permissions.hasPermission(account, Permission.REVIEW)) {
                refresh();
            }
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private ComboBox<SupplyItem> catalog() throws SQLException {
        ComboBox<SupplyItem> catalog = new ComboBox<>(FXCollections.observableArrayList(requests.getCatalog(account)));
        catalog.setPromptText("Supply item");
        return catalog;
    }

    private ComboBox<AidKit> kitCatalog() throws SQLException {
        ComboBox<AidKit> catalog = new ComboBox<>(
                FXCollections.observableArrayList(requests.getAvailableKits(account)));
        catalog.setPromptText("Aid kit (optional)");
        catalog.setConverter(new StringConverter<>() {
            @Override
            public String toString(AidKit kit) {
                return kit == null ? "" : kit.getKitName() + " (" + kit.getTotalUnitCount(1) + " units)";
            }

            @Override
            public AidKit fromString(String value) {
                return null;
            }
        });
        return catalog;
    }

    private record IntakeEntry(RequestLine itemLine, Integer kitId, String kitName, int kitQty) {
    }

    private Spinner<Integer> quantity() {
        Spinner<Integer> spinner = new Spinner<>(1, Integer.MAX_VALUE, 1);
        spinner.setEditable(true);
        spinner.setPrefWidth(95);
        return spinner;
    }

    private int readQuantity(Spinner<Integer> spinner) {
        try {
            int value = Integer.parseInt(spinner.getEditor().getText().trim());
            if (value > 0) {
                return value;
            }
        } catch (NumberFormatException ignored) {
            // Report the same input error for non-numeric and non-positive quantities.
        }
        throw new IllegalArgumentException("Enter a positive whole-number quantity.");
    }

    private Dialog<ButtonType> dialog(String title, Node body) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(title);
        dialog.getDialogPane().setContent(body);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        return dialog;
    }

    private void preview() {
        clearPreview();
        try {
            AllocationPolicy policy = policySelector.getValue();
            if (policy == null) {
                throw new IllegalStateException("Select an allocation policy.");
            }
            AllocationPlan plan = allocations.preview(account, policy);
            previewedPlan = plan;
            previewedPolicy = policy;
            applyButton.setDisable(plan.lines().isEmpty());

            previewLinesTable.getItems().setAll(plan.lines());
            unmetTable.getItems().setAll(plan.unmetNeeds());

            int allocatedUnits = plan.lines().stream().mapToInt(AllocationPlan.Line::quantity).sum();
            int unmetUnits = plan.unmetNeeds().stream().mapToInt(AllocationPlan.UnmetNeed::quantity).sum();
            previewSummary.setText(String.format(
                    "%s preview (not saved yet): %d lot line(s), %d unit(s) to allocate  |  %d unmet line(s), %d unit(s) short.",
                    policy.name(), plan.lines().size(), allocatedUnits, plan.unmetNeeds().size(), unmetUnits));
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void applyPreview() {
        if (previewedPlan == null || previewedPolicy == null) {
            applyButton.setDisable(true);
            return;
        }
        try {
            int reservedCount = previewedPlan.lines().size();
            int reservedUnits = previewedPlan.lines().stream().mapToInt(AllocationPlan.Line::quantity).sum();
            int unmetCount = previewedPlan.unmetNeeds().size();
            int unmetUnits = previewedPlan.unmetNeeds().stream().mapToInt(AllocationPlan.UnmetNeed::quantity).sum();
            String policyName = previewedPolicy.name();

            allocations.apply(account, previewedPlan, previewedPolicy);
            clearPreview();
            String shortageNote = unmetCount > 0
                    ? String.format(" | %d shortage alert(s) recorded (%d unit(s) short).", unmetCount, unmetUnits)
                    : "";
            status.setText(String.format(
                    "%s plan applied: %d unit(s) reserved across %d lot line(s). See Planned & Reserved tab.%s",
                    policyName, reservedUnits, reservedCount, shortageNote));
            try {
                refresh();
            } catch (SQLException ex) {
                UiKit.error(ex);
            }
        } catch (SQLException | RuntimeException ex) {
            clearPreview();
            if (ex instanceof AllocationService.StalePlanException) {
                status.setText("Stock or request demand changed. Refreshed preview shown below.");
                try {
                    refresh();
                } catch (SQLException refreshEx) {
                    UiKit.error(refreshEx);
                }
                preview();
            } else {
                status.setText("Plan was not applied. Refresh the preview and try again.");
                UiKit.error(ex);
            }
        }
    }

    private void clearPreview() {
        previewedPlan = null;
        previewedPolicy = null;
        applyButton.setDisable(true);
        previewLinesTable.getItems().clear();
        unmetTable.getItems().clear();
        previewSummary.setText("Select an allocation policy and click Preview selected policy.");
    }

    private AllocationReservationView selectedReservationRow() {
        if (groupByRequestCheck.isSelected()) {
            AllocationReservationView detail = groupedLotDetailTable.getSelectionModel().getSelectedItem();
            if (detail != null) {
                return detail;
            }
            GroupedReservedRequestRow grouped = groupedReservedTable.getSelectionModel().getSelectedItem();
            if (grouped != null && !grouped.lines().isEmpty()) {
                return grouped.lines().get(0);
            }
            return null;
        }
        return reservedTable.getSelectionModel().getSelectedItem();
    }

    private void updateDeliveryControls() {
        primaryActionsBox.getChildren().clear();
        secondaryActionsBox.getChildren().clear();
        calloutBox.getChildren().clear();
        stepperBar.getChildren().clear();

        AllocationReservationView row = selectedReservationRow();
        if (row == null) {
            inspectorTitle.setText("No allocation selected");
            inspectorMeta.setText("Select a reserved allocation row above to inspect progress and take action.");
            setNodeVisible(statusPill, false);
            setNodeVisible(stepperBar, false);
            setNodeVisible(calloutBox, false);
            setNodeVisible(actionSeparator, false);
            setNodeVisible(actionBar, false);
            return;
        }

        Delivery delivery = deliveriesByAllocation.get(row.allocationId());
        boolean isActiveReservation = "ACTIVE".equals(row.reservationStatus());
        boolean isNotScheduled = "NOT_SCHEDULED".equals(row.deliveryState()) && delivery == null;
        boolean isReleased = "RELEASED".equals(row.reservationStatus());

        inspectorTitle.setText(String.format("Allocation #%d · Request #%d (%s)",
                row.allocationId(), row.requestId(), row.requesterName()));
        inspectorMeta.setText(buildInspectorMeta(row, delivery));

        String stateCode = isReleased ? "RELEASED"
                : (delivery != null ? delivery.getStateCode() : row.deliveryState());
        applyStatusPill(stateCode);

        if (!isReleased) {
            buildLifecycleStepper(stateCode);
            setNodeVisible(stepperBar, true);
        } else {
            setNodeVisible(stepperBar, false);
        }

        populateCallout(delivery, isReleased);
        setNodeVisible(calloutBox, !calloutBox.getChildren().isEmpty());

        if (isActiveReservation && isNotScheduled) {
            if (canDispatch) {
                primaryActionsBox.getChildren().add(styledButton(
                        "Schedule Delivery →", "primary-button", e -> scheduleSelectedDelivery()));
            }
            if (canReview) {
                secondaryActionsBox.getChildren().add(styledButton(
                        "Release Reservation", "danger-button", e -> releaseSelectedAllocation()));
            }
        } else if (delivery != null && canDispatch && !isReleased) {
            if (delivery.canPerform(DeliveryAction.PICK_UP)) {
                String label = delivery.hasBeenPickedUp() ? "Resume Pickup →" : "Confirm Pickup →";
                primaryActionsBox.getChildren().add(styledButton(
                        label, "primary-button", e -> pickUpSelectedDelivery()));
            }
            if (delivery.canPerform(DeliveryAction.HAND_OFF)) {
                primaryActionsBox.getChildren().add(styledButton(
                        "Confirm Handoff ✓", "success-button", e -> handOffSelectedDelivery()));
            }
            if (delivery.canPerform(DeliveryAction.RETRY)) {
                primaryActionsBox.getChildren().add(styledButton(
                        "Retry Delivery ↻", "primary-button", e -> retrySelectedDelivery()));
            }
            if (delivery.canPerform(DeliveryAction.FAIL)) {
                secondaryActionsBox.getChildren().add(styledButton(
                        "Record Failure", "warning-button", e -> failSelectedDelivery()));
            }
            if (delivery.canPerform(DeliveryAction.CANCEL) && !delivery.hasBeenPickedUp()) {
                secondaryActionsBox.getChildren().add(styledButton(
                        "Cancel Delivery", "danger-button", e -> cancelSelectedDelivery()));
            }
        }

        boolean hasActions = !primaryActionsBox.getChildren().isEmpty()
                || !secondaryActionsBox.getChildren().isEmpty();
        setNodeVisible(actionSeparator, hasActions);
        setNodeVisible(actionBar, hasActions);
    }

    private String buildInspectorMeta(AllocationReservationView row, Delivery delivery) {
        StringBuilder meta = new StringBuilder(String.format(
                "%s (%d unit(s) · Lot #%d)  ·  Policy: %s  ·  Reservation: %s",
                row.itemName(), row.allocatedQuantity(), row.lotId(),
                row.policyName(), row.reservationStatus()));
        if (delivery != null) {
            meta.append("  ·  Delivery #").append(delivery.getDeliveryId());
            if (delivery.hasBeenPickedUp()) {
                meta.append("  ·  Picked up ").append(delivery.getPickedUpAt());
            }
            if (delivery.getHandedOffAt() != null) {
                meta.append("  ·  Handed off ").append(delivery.getHandedOffAt());
            }
        }
        return meta.toString();
    }

    private void applyStatusPill(String stateCode) {
        statusPill.getStyleClass().removeAll("pill-neutral", "pill-blue", "pill-teal", "pill-red", "pill-green");
        String label;
        String pillClass;
        switch (stateCode) {
            case "SCHEDULED" -> {
                label = "SCHEDULED";
                pillClass = "pill-blue";
            }
            case "PICKED_UP" -> {
                label = "PICKED UP";
                pillClass = "pill-teal";
            }
            case "FAILED" -> {
                label = "FAILED";
                pillClass = "pill-red";
            }
            case "HANDED_OFF" -> {
                label = "HANDED OFF";
                pillClass = "pill-green";
            }
            case "RELEASED" -> {
                label = "RELEASED";
                pillClass = "pill-neutral";
            }
            default -> {
                label = "NOT SCHEDULED";
                pillClass = "pill-neutral";
            }
        }
        statusPill.setText(label);
        statusPill.getStyleClass().add(pillClass);
        setNodeVisible(statusPill, true);
    }

    private void buildLifecycleStepper(String stateCode) {
        int currentStep = switch (stateCode) {
            case "SCHEDULED" -> 1;
            case "PICKED_UP", "FAILED" -> 2;
            case "HANDED_OFF" -> 3;
            default -> 0;
        };
        boolean isFailed = "FAILED".equals(stateCode);
        String[] labels = {"Reserved", "Scheduled", isFailed ? "Failed" : "Picked Up", "Handed Off"};

        for (int i = 0; i < labels.length; i++) {
            String chipText;
            String chipStyle;
            if (i < currentStep) {
                chipText = "✓ " + labels[i];
                chipStyle = "step-done";
            } else if (i == currentStep) {
                chipText = (i + 1) + ". " + labels[i];
                chipStyle = isFailed ? "step-failed" : ("HANDED_OFF".equals(stateCode) ? "step-done" : "step-active");
                if ("HANDED_OFF".equals(stateCode)) {
                    chipText = "✓ " + labels[i];
                }
            } else {
                chipText = (i + 1) + ". " + labels[i];
                chipStyle = "step-upcoming";
            }
            Label chip = new Label(chipText);
            chip.getStyleClass().addAll("step-chip", chipStyle);
            stepperBar.getChildren().add(chip);
            if (i < labels.length - 1) {
                Label arrow = new Label("→");
                arrow.getStyleClass().add("step-arrow");
                stepperBar.getChildren().add(arrow);
            }
        }
    }

    private void populateCallout(Delivery delivery, boolean isReleased) {
        if (isReleased) {
            String reason = (delivery != null && delivery.getFailureReason() != null
                    && !delivery.getFailureReason().isBlank())
                    ? " (" + delivery.getFailureReason() + ")"
                    : "";
            addCallout("Reservation released" + reason
                    + " — stock has returned to the usable pool and can be re-allocated.",
                    "callout-muted", "#475569");
            return;
        }
        if (delivery == null) {
            return;
        }
        if ("FAILED".equals(delivery.getStateCode())) {
            String reason = delivery.getFailureReason() == null ? "No reason recorded" : delivery.getFailureReason();
            String msg = "Delivery attempt failed: " + reason
                    + (delivery.hasBeenPickedUp()
                    ? "  ·  Stock was already picked up; retrying will not deduct inventory twice."
                    : "");
            addCallout(msg, "callout-error", "#991B1B");
        } else if ("HANDED_OFF".equals(delivery.getStateCode())) {
            String at = delivery.getHandedOffAt() == null ? "" : " at " + delivery.getHandedOffAt();
            addCallout("✓ Handoff confirmed" + at + " — delivery is complete and further confirmations are blocked.",
                    "callout-success", "#166534");
        }
    }

    private void addCallout(String text, String boxClass, String textHex) {
        calloutBox.getStyleClass().setAll(boxClass);
        Label label = new Label(text);
        label.setWrapText(true);
        label.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: " + textHex + ";");
        calloutBox.getChildren().setAll(label);
    }

    private static Button styledButton(String text, String styleClass,
                                       javafx.event.EventHandler<ActionEvent> handler) {
        Button button = new Button(text);
        if (styleClass != null && !styleClass.isBlank()) {
            button.getStyleClass().add(styleClass);
        }
        button.setOnAction(handler);
        return button;
    }

    private static void setNodeVisible(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private void releaseSelectedAllocation() {
        AllocationReservationView row = selectedReservationRow();
        if (row == null) {
            return;
        }
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Release Reservation");
        confirm.setHeaderText(null);
        confirm.setContentText("Release Allocation #" + row.allocationId()
                + " for Request #" + row.requestId() + "? Reserved stock will become usable again.");
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }
        try {
            allocations.releaseAllocation(account, row.allocationId());
            refresh();
            status.setText("Allocation #" + row.allocationId()
                    + " released; stock returned to usable pool and request can be re-allocated.");
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void scheduleSelectedDelivery() {
        AllocationReservationView row = selectedReservationRow();
        if (row == null) {
            return;
        }
        try {
            Delivery created = deliveries.schedule(account, row.allocationId());
            refresh();
            status.setText("Delivery #" + created.getDeliveryId()
                    + " scheduled for Allocation #" + row.allocationId() + ".");
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void pickUpSelectedDelivery() {
        Delivery delivery = requireSelectedDelivery();
        if (delivery == null) {
            return;
        }
        boolean alreadyConsumed = delivery.hasBeenPickedUp();
        try {
            Delivery updated = deliveries.pickUp(account, delivery.getDeliveryId());
            refresh();
            status.setText(alreadyConsumed
                    ? "Delivery #" + updated.getDeliveryId()
                    + " picked up again after retry (already-consumed stock was not deducted twice)."
                    : "Delivery #" + updated.getDeliveryId()
                    + " picked up; reserved stock deducted from on-hand inventory.");
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void failSelectedDelivery() {
        Delivery delivery = requireSelectedDelivery();
        if (delivery == null) {
            return;
        }
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Record Delivery Failure");
        dialog.setHeaderText("Delivery #" + delivery.getDeliveryId());
        dialog.setContentText("Failure reason:");
        dialog.showAndWait().ifPresent(reason -> {
            try {
                Delivery updated = deliveries.fail(account, delivery.getDeliveryId(), reason);
                refresh();
                status.setText("Delivery #" + updated.getDeliveryId()
                        + " marked FAILED: " + updated.getFailureReason());
            } catch (SQLException | RuntimeException ex) {
                UiKit.error(ex);
            }
        });
    }

    private void retrySelectedDelivery() {
        Delivery delivery = requireSelectedDelivery();
        if (delivery == null) {
            return;
        }
        try {
            Delivery updated = deliveries.retry(account, delivery.getDeliveryId());
            refresh();
            status.setText("Delivery #" + updated.getDeliveryId()
                    + " retried and returned to SCHEDULED.");
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void handOffSelectedDelivery() {
        Delivery delivery = requireSelectedDelivery();
        if (delivery == null) {
            return;
        }
        try {
            Delivery updated = deliveries.handOff(account, delivery.getDeliveryId());
            refresh();
            status.setText("Delivery #" + updated.getDeliveryId()
                    + " handed off and allocation completed.");
        } catch (SQLException | RuntimeException ex) {
            UiKit.error(ex);
        }
    }

    private void cancelSelectedDelivery() {
        Delivery delivery = requireSelectedDelivery();
        if (delivery == null) {
            return;
        }
        TextInputDialog dialog = new TextInputDialog("Coordinator cancelled");
        dialog.setTitle("Cancel Delivery");
        dialog.setHeaderText("Delivery #" + delivery.getDeliveryId());
        dialog.setContentText("Cancellation reason (optional):");
        dialog.showAndWait().ifPresent(reason -> {
            try {
                Delivery updated = deliveries.cancel(account, delivery.getDeliveryId(), reason);
                refresh();
                status.setText("Delivery #" + updated.getDeliveryId()
                        + " cancelled and its stock reservations were released.");
            } catch (SQLException | RuntimeException ex) {
                UiKit.error(ex);
            }
        });
    }

    private Delivery requireSelectedDelivery() {
        AllocationReservationView row = selectedReservationRow();
        if (row == null) {
            return null;
        }
        Delivery delivery = deliveriesByAllocation.get(row.allocationId());
        if (delivery == null) {
            status.setText("Schedule a delivery for Allocation #" + row.allocationId() + " first.");
        }
        return delivery;
    }

    private record AllocationCandidateRow(
            AssistanceRequest request,
            int requestedTotal,
            int reservedTotal,
            int remainingTotal,
            String itemsBreakdown
    ) {
        static AllocationCandidateRow from(AssistanceRequest request, Map<Integer, Integer> committedByItem) {
            int requested = 0;
            int reserved = 0;
            List<String> itemNotes = new ArrayList<>();
            for (RequestLine line : request.lines()) {
                int lineReserved = Math.min(line.quantity(), committedByItem.getOrDefault(line.requestItemId(), 0));
                int lineRemaining = Math.max(0, line.quantity() - lineReserved);
                requested += line.quantity();
                reserved += lineReserved;
                itemNotes.add(String.format("%s: %d req · %d res · %d left",
                        line.itemName(), line.quantity(), lineReserved, lineRemaining));
            }
            String breakdown = itemNotes.isEmpty() ? "No items" : String.join("\n", itemNotes);
            return new AllocationCandidateRow(request, requested, reserved, Math.max(0, requested - reserved), breakdown);
        }
    }

    private record GroupedReservedRequestRow(
            int requestId,
            String requesterName,
            int urgency,
            String policies,
            String itemsSummary,
            int totalRequested,
            int totalReserved,
            String deliveryStates,
            List<AllocationReservationView> lines
    ) {
        static List<GroupedReservedRequestRow> from(List<AllocationReservationView> allLines) {
            Map<Integer, List<AllocationReservationView>> byRequest = new LinkedHashMap<>();
            for (AllocationReservationView row : allLines) {
                byRequest.computeIfAbsent(row.requestId(), ignored -> new ArrayList<>()).add(row);
            }

            List<GroupedReservedRequestRow> grouped = new ArrayList<>();
            for (Map.Entry<Integer, List<AllocationReservationView>> entry : byRequest.entrySet()) {
                List<AllocationReservationView> reqLines = entry.getValue();
                AllocationReservationView first = reqLines.get(0);

                Map<String, List<AllocationReservationView>> byItem = new LinkedHashMap<>();
                for (AllocationReservationView row : reqLines) {
                    byItem.computeIfAbsent(row.itemName(), ignored -> new ArrayList<>()).add(row);
                }

                int totalReq = 0;
                int totalRes = 0;
                List<String> itemSummaries = new ArrayList<>();
                for (Map.Entry<String, List<AllocationReservationView>> itemEntry : byItem.entrySet()) {
                    List<AllocationReservationView> itemRows = itemEntry.getValue();
                    int itemReq = itemRows.get(0).requestedQuantity();
                    int itemRes = itemRows.stream()
                            .filter(r -> !"RELEASED".equals(r.reservationStatus()))
                            .mapToInt(AllocationReservationView::allocatedQuantity)
                            .sum();
                    totalReq += itemReq;
                    totalRes += itemRes;
                    String lotsText = itemRows.stream()
                            .map(r -> "Lot #" + r.lotId() + " × " + r.allocatedQuantity())
                            .collect(Collectors.joining(", "));
                    itemSummaries.add(String.format("%s: %d / %d res (%s)",
                            itemEntry.getKey(), itemRes, itemReq, lotsText));
                }

                String policies = reqLines.stream()
                        .map(AllocationReservationView::policyName)
                        .distinct()
                        .collect(Collectors.joining(", "));
                String deliveries = reqLines.stream()
                        .map(AllocationReservationView::deliveryState)
                        .distinct()
                        .collect(Collectors.joining(", "));

                grouped.add(new GroupedReservedRequestRow(
                        first.requestId(),
                        first.requesterName(),
                        first.urgency(),
                        policies,
                        String.join("\n", itemSummaries),
                        totalReq,
                        totalRes,
                        deliveries,
                        List.copyOf(reqLines)));
            }
            return grouped;
        }
    }
}
