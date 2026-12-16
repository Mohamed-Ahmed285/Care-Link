package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.AllocationPlan;
import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.PartnerOrganization;
import com.example.carelink.model.Permission;
import com.example.carelink.model.RequestLine;
import com.example.carelink.model.RequestType;
import com.example.carelink.model.SupplyItem;
import com.example.carelink.service.AllocationPolicy;
import com.example.carelink.service.AllocationService;
import com.example.carelink.service.AssistanceRequestService;
import com.example.carelink.service.FifoAllocation;
import com.example.carelink.service.PermissionService;
import com.example.carelink.service.UrgencyFirstAllocation;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class RequestsPage {
    private final Account account;
    private final AssistanceRequestService requests;
    private final AllocationService allocations;
    private final PermissionService permissions;
    private final TableView<AssistanceRequest> table = new TableView<>();
    private final ComboBox<AllocationPolicy> policySelector = new ComboBox<>();
    private final Button applyButton = UiKit.primary("Apply plan");
    private final Label details = new Label("Select a request to see its details.");
    private final Label status = new Label();
    private AllocationPlan previewedPlan;
    private AllocationPolicy previewedPolicy;

    public RequestsPage(Account account, AssistanceRequestService requests,
                        AllocationService allocations, PermissionService permissions) {
        this.account = account;
        this.requests = requests;
        this.allocations = allocations;
        this.permissions = permissions;
    }

    public Node build() {
        VBox content = new VBox(12);
        try {
            if (permissions.hasPermission(account, Permission.INTAKE)) {
                Button submit = UiKit.primary("New request");
                submit.setOnAction(event -> openIntake());
                content.getChildren().add(submit);
            }
            if (permissions.hasPermission(account, Permission.REVIEW)) {
                content.getChildren().add(reviewPanel());
                refresh();
            }
        } catch (SQLException ex) {
            status.setText(ex.getMessage());
        }
        status.setWrapText(true);
        return UiKit.page("COORDINATION", "Assistance Requests", "Submit and review requests.", content, status);
    }

    private Node reviewPanel() {
        table.getColumns().add(UiKit.column("ID", 55, request -> String.valueOf(request.id())));
        table.getColumns().add(UiKit.column("Requester", 175, AssistanceRequest::requester));
        table.getColumns().add(UiKit.column("Type", 100, request -> request.type().name()));
        table.getColumns().add(UiKit.column("Urgency", 80, request -> String.valueOf(request.urgency())));
        table.getColumns().add(UiKit.column("Status", 145, request -> request.status().name()));
        table.setPlaceholder(new Label("No requests have been submitted."));
        table.setPrefHeight(285);
        UiKit.fit(table);

        Button approve = UiKit.primary("Verify and approve");
        Button reject = UiKit.secondary("Reject");
        Button addItem = UiKit.secondary("Add request item");
        Button preview = UiKit.secondary("Preview selected policy");
        policySelector.getItems().setAll(new FifoAllocation(), new UrgencyFirstAllocation());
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
        applyButton.setDisable(true);
        applyButton.setOnAction(event -> applyPreview());
        details.setWrapText(true);
        table.getSelectionModel().selectedItemProperty().addListener((obs, old, request) -> {
            boolean reviewable = request != null && request.status().canReview();
            approve.setDisable(!reviewable);
            reject.setDisable(!reviewable);
            addItem.setDisable(!reviewable);
            details.setText(request == null ? "Select a request to see its details." : describe(request));
        });
        approve.setDisable(true);
        reject.setDisable(true);
        addItem.setDisable(true);
        approve.setOnAction(event -> approve(table.getSelectionModel().getSelectedItem()));
        reject.setOnAction(event -> reject(table.getSelectionModel().getSelectedItem()));
        addItem.setOnAction(event -> addItem(table.getSelectionModel().getSelectedItem()));
        preview.setOnAction(event -> preview());
        return UiKit.card("Request review", table, details,
                new FlowPane(8, 8, approve, reject, addItem, new Label("Allocation policy"), policySelector,
                        preview, applyButton));
    }

    private void refresh() throws SQLException {
        AssistanceRequest selected = table.getSelectionModel().getSelectedItem();
        List<AssistanceRequest> all = requests.getRequests(account);
        table.getItems().setAll(all);
        if (selected != null) {
            all.stream().filter(request -> request.id() == selected.id()).findFirst()
                    .ifPresent(table.getSelectionModel()::select);
        }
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
            text.append("\n").append(request.details());
        }
        if (request.lines().isEmpty()) {
            text.append("\nNo catalog items linked.");
        }
        for (RequestLine line : request.lines()) {
            text.append("\n").append(line.itemName()).append(" × ").append(line.quantity());
        }
        if (request.rejectionReason() != null) {
            text.append("\nRejection reason: ").append(request.rejectionReason());
        }
        return text.toString();
    }

    private void approve(AssistanceRequest request) {
        try {
            AssistanceRequest reviewed = requests.verifyAndReview(account, request.id());
            status.setText(reviewed.rejectionReason() == null ? "Request #" + request.id() + " approved."
                    : "Request #" + request.id() + " rejected. " + reviewed.rejectionReason());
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
            List<RequestLine> lines = new ArrayList<>();
            ListView<String> summary = new ListView<>();
            summary.setPrefHeight(88);
            Button add = UiKit.secondary("Add item");
            Button remove = UiKit.secondary("Remove selected item");
            add.setOnAction(event -> {
                SupplyItem selected = item.getValue();
                if (selected == null || lines.stream().anyMatch(line -> line.itemId() == selected.getItemId())) {
                    UiKit.info("Request items", "Choose a catalog item that is not already on the request.");
                    return;
                }
                try {
                    int requested = readQuantity(count);
                    lines.add(new RequestLine(0, 0, selected.getItemId(), selected.getItemName(), requested));
                    summary.getItems().add(selected.getItemName() + " × " + requested);
                } catch (IllegalArgumentException ex) {
                    UiKit.error(ex);
                }
            });
            remove.setOnAction(event -> {
                int index = summary.getSelectionModel().getSelectedIndex();
                if (index >= 0) {
                    lines.remove(index);
                    summary.getItems().remove(index);
                }
            });
            VBox form = new VBox(8, requester, phone, address, partner, new HBox(8, new Label("Type"), type,
                    new Label("Urgency"), urgency), refrigerated, notes, new HBox(8, item, count, add),
                    summary, remove);
            Dialog<ButtonType> dialog = dialog("New assistance request", form);
            Node submit = dialog.getDialogPane().lookupButton(ButtonType.OK);
            ((Button) submit).setText("Submit request");
            submit.addEventFilter(ActionEvent.ACTION, event -> {
                try {
                    Integer partnerId = partner.getValue() == null ? null : partner.getValue().getPartnerId();
                    int id = requests.submit(account, requester.getText(), phone.getText(), address.getText(),
                            partnerId, type.getValue(), urgency.getValue(),
                            type.getValue() == RequestType.FOOD && refrigerated.isSelected(), notes.getText(), lines);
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
            StringBuilder text = new StringBuilder(policy.name()).append(" lot allocations\n");
            if (plan.lines().isEmpty()) {
                text.append("No stock allocated.\n");
            }
            for (AllocationPlan.Line line : plan.lines()) {
                text.append(describeLine(line.requestLine(), line.quantity())).append(" from lot #")
                        .append(line.lotId()).append(line.expiryDate() == null ? "" : " · expires " + line.expiryDate())
                        .append("\n");
            }
            text.append("\nUnmet demand\n");
            if (plan.unmetNeeds().isEmpty()) {
                text.append("No unmet demand.");
            }
            for (AllocationPlan.UnmetNeed need : plan.unmetNeeds()) {
                text.append(describeLine(need.requestLine(), need.quantity())).append("\n");
            }
            TextArea preview = new TextArea(text.toString());
            preview.setEditable(false);
            preview.setWrapText(true);
            preview.setPrefColumnCount(56);
            Dialog<ButtonType> dialog = dialog(policy.name() + " allocation preview", preview);
            dialog.getDialogPane().getButtonTypes().setAll(ButtonType.CLOSE);
            dialog.showAndWait();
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
            allocations.apply(account, previewedPlan, previewedPolicy);
            clearPreview();
            status.setText("Allocation plan applied. Stock has been reserved.");
            try {
                refresh();
            } catch (SQLException ex) {
                UiKit.error(ex);
            }
        } catch (SQLException | RuntimeException ex) {
            clearPreview();
            if (ex instanceof AllocationService.StalePlanException) {
                status.setText("Stock or request demand changed. Showing an updated preview.");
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
    }

    private String describeLine(RequestLine line, int quantity) {
        return "Request #" + line.requestId() + " · " + line.itemName() + " × " + quantity;
    }
}
