package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.DonationDelivery;
import com.example.carelink.model.DonationItemLine;
import com.example.carelink.model.PartnerOrganization;
import com.example.carelink.model.StockLot;
import com.example.carelink.model.SupplyItem;
import com.example.carelink.service.InventoryService;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Warehouse & Coordinator workbench for managing supply items, receiving donations,
 * and confirming expected donor pledges.
 */
public class StockManagementPanel extends VBox {

    private record SourceChoice(Integer donorId, Integer partnerId, String label) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record DeliveryDraftLine(SupplyItem item, int quantity, String expiryDate) {
    }

    private static final String SOURCE_DONOR = "Donor Account";
    private static final String SOURCE_PARTNER = "Partner Organization";

    private final Account account;
    private final InventoryService inventoryService;
    private final Runnable onDataChanged;

    private final TableView<SupplyItem> itemTable = new TableView<>();
    private final TextField itemNameField = new TextField();
    private final ComboBox<String> itemCategoryBox = new ComboBox<>();
    private final TextField itemUnitField = new TextField();
    private final TextField itemDescField = new TextField();
    private final CheckBox itemActiveBox = new CheckBox("Active");
    private final CheckBox itemRequiresExpiryBox = new CheckBox("Requires expiry date");
    private SupplyItem selectedItem;

    private final ComboBox<String> sourceTypeBox = new ComboBox<>();
    private final ComboBox<SourceChoice> sourceChoiceBox = new ComboBox<>();
    private final ComboBox<SupplyItem> receiveItemBox = new ComboBox<>();
    private final TextField receiveQtyField = new TextField();
    private final Label receiveExpiryLabel = UiKit.fieldLabel("Expiry date");
    private final DatePicker receiveExpiryPicker = UiKit.datePicker("yyyy-MM-dd (optional)");
    private final TextField receiveNotesField = new TextField();
    private final ObservableList<DeliveryDraftLine> deliveryDraftLines = FXCollections.observableArrayList();
    private final TableView<DeliveryDraftLine> deliveryDraftTable = new TableView<>(deliveryDraftLines);

    private final TableView<DonationDelivery> pendingTable = new TableView<>();

    public StockManagementPanel(Account account, InventoryService inventoryService) {
        this(account, inventoryService, () -> {});
    }

    public StockManagementPanel(Account account, InventoryService inventoryService, Runnable onDataChanged) {
        super(18);
        this.account = account;
        this.inventoryService = inventoryService;
        this.onDataChanged = onDataChanged == null ? () -> {} : onDataChanged;

        getChildren().addAll(
                buildCatalogCard(),
                buildReceiveDeliveryCard(),
                buildPendingPledgesCard()
        );
        reload();
    }

    private Node buildCatalogCard() {
        itemTable.getColumns().addAll(
                UiKit.<SupplyItem>column("ID", 45, i -> String.valueOf(i.getItemId())),
                UiKit.<SupplyItem>column("Name", 160, SupplyItem::getItemName),
                UiKit.<SupplyItem>column("Category", 110, SupplyItem::getCategory),
                UiKit.<SupplyItem>column("Unit", 80, SupplyItem::getUnit),
                UiKit.<SupplyItem>column("Expiry Req.", 80, i -> UiKit.yesNo(i.requiresExpiry())),
                UiKit.<SupplyItem>column("Active", 65, i -> UiKit.yesNo(i.isActive())),
                UiKit.<SupplyItem>column("Description", 200, i -> nullToEmpty(i.getDescription()))
        );
        UiKit.fit(itemTable);
        itemTable.setPrefHeight(170);
        itemTable.getSelectionModel().selectedItemProperty().addListener((obs, old, item) -> selectItem(item));

        itemCategoryBox.setEditable(true);
        itemCategoryBox.setItems(FXCollections.observableArrayList("FOOD", "HYGIENE", "SHELTER", "MEDICAL", "OTHER"));
        setCategoryValue("FOOD");
        itemActiveBox.setSelected(true);
        itemUnitField.setPromptText("e.g. KG, LITER, PIECE");

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(8);
        addGridField(form, 0, 0, "Item name", itemNameField);
        addGridField(form, 1, 0, "Category", itemCategoryBox);
        addGridField(form, 2, 0, "Unit", itemUnitField);
        addGridField(form, 0, 2, "Description", itemDescField);
        GridPane.setColumnSpan(itemDescField, 2);
        for (Node n : new Node[]{itemNameField, itemCategoryBox, itemUnitField, itemDescField}) {
            GridPane.setHgrow(n, Priority.ALWAYS);
            if (n instanceof Region r) {
                r.setMaxWidth(Double.MAX_VALUE);
            }
        }

        Button addBtn = UiKit.primary("Add item");
        Button saveBtn = UiKit.primary("Save changes");
        Button deleteBtn = new Button("Delete item");
        deleteBtn.setStyle("-fx-background-color: #F8E6E4; -fx-text-fill: #9E2F26; "
                + "-fx-font-weight: bold; -fx-background-radius: 5; -fx-padding: 9 18 9 18; -fx-cursor: hand;");
        Button clearBtn = UiKit.secondary("Clear form");
        addBtn.setOnAction(e -> addItem());
        saveBtn.setOnAction(e -> saveItem());
        deleteBtn.setOnAction(e -> deleteItem());
        clearBtn.setOnAction(e -> {
            itemTable.getSelectionModel().clearSelection();
            selectItem(null);
        });

        return UiKit.card("Supply items catalog", itemTable, form,
                new HBox(18, itemActiveBox, itemRequiresExpiryBox),
                new HBox(10, addBtn, saveBtn, deleteBtn, clearBtn));
    }

    private Node buildReceiveDeliveryCard() {
        sourceTypeBox.setItems(FXCollections.observableArrayList(SOURCE_DONOR, SOURCE_PARTNER));
        sourceTypeBox.setValue(SOURCE_DONOR);
        sourceTypeBox.setOnAction(e -> refreshSourceChoices());

        receiveItemBox.valueProperty().addListener((obs, old, item) -> updateReceiveExpiryHint(item));
        receiveQtyField.setPromptText("e.g. 20");
        receiveNotesField.setPromptText("Optional delivery notes");

        GridPane form = new GridPane();
        form.setHgap(12);
        form.setVgap(8);
        addGridField(form, 0, 0, "Source type", sourceTypeBox);
        addGridField(form, 1, 0, "Donor / Partner", sourceChoiceBox);
        addGridField(form, 2, 0, "Supply item", receiveItemBox);
        addGridField(form, 0, 2, "Quantity", receiveQtyField);
        form.add(receiveExpiryLabel, 1, 2);
        form.add(receiveExpiryPicker, 1, 3);
        addGridField(form, 2, 2, "Notes", receiveNotesField);
        for (Node n : new Node[]{sourceTypeBox, sourceChoiceBox, receiveItemBox,
                receiveQtyField, receiveExpiryPicker, receiveNotesField}) {
            GridPane.setHgrow(n, Priority.ALWAYS);
            if (n instanceof Region r) {
                r.setMaxWidth(Double.MAX_VALUE);
            }
        }

        deliveryDraftTable.getColumns().addAll(
                UiKit.<DeliveryDraftLine>column("Supply Item", 180, l -> l.item().getItemName()),
                UiKit.<DeliveryDraftLine>column("Unit", 80, l -> l.item().getUnit()),
                UiKit.<DeliveryDraftLine>column("Quantity", 85, l -> String.valueOf(l.quantity())),
                UiKit.<DeliveryDraftLine>column("Expiry Date", 115, l -> l.expiryDate() == null ? "None" : l.expiryDate())
        );
        UiKit.fit(deliveryDraftTable);
        deliveryDraftTable.setPrefHeight(125);
        deliveryDraftTable.setPlaceholder(new Label("No items queued yet. Add items or fill the row above and record directly."));

        Button addDeliveryItemBtn = UiKit.secondary("Add item to delivery");
        addDeliveryItemBtn.setOnAction(e -> addDeliveryDraftLine());

        Button removeDeliveryItemBtn = UiKit.secondary("Remove selected item");
        removeDeliveryItemBtn.setOnAction(e -> {
            DeliveryDraftLine selected = deliveryDraftTable.getSelectionModel().getSelectedItem();
            if (selected == null) {
                UiKit.error(new IllegalArgumentException("Select an item in the delivery list first."));
                return;
            }
            deliveryDraftLines.remove(selected);
        });

        Button receiveBtn = UiKit.primary("Record Delivery & Add Lots");
        receiveBtn.setOnAction(e -> recordDelivery());

        return UiKit.card("Record incoming delivery & stock lot", form,
                new HBox(10, addDeliveryItemBtn, removeDeliveryItemBtn),
                new VBox(4, UiKit.fieldLabel("Items in this delivery"), deliveryDraftTable),
                receiveBtn);
    }

    private Node buildPendingPledgesCard() {
        pendingTable.getColumns().addAll(
                UiKit.<DonationDelivery>column("ID", 50, d -> String.valueOf(d.getDonationId())),
                UiKit.<DonationDelivery>column("Source", 160, DonationDelivery::getSourceDisplay),
                UiKit.<DonationDelivery>column("Status", 90, d -> d.getStatus().name()),
                UiKit.<DonationDelivery>wrappedColumn("Pledge Details / Notes", 340, d -> UiKit.formatPledgeDisplay(d.getNotes()))
        );
        UiKit.fit(pendingTable);
        pendingTable.setPrefHeight(185);

        Button confirmBtn = UiKit.primary("Mark Received & Add to Stock");
        Button cancelBtn = UiKit.secondary("Cancel Pledge");
        confirmBtn.setOnAction(e -> confirmExpectedPledge());
        cancelBtn.setOnAction(e -> cancelExpectedPledge());

        return UiKit.card("Pending donor pledges (EXPECTED)", pendingTable,
                new HBox(10, confirmBtn, cancelBtn));
    }

    public void reload() {
        Integer keepSelectedItemId = selectedItem == null ? null : selectedItem.getItemId();
        Integer keepReceiveItemId = receiveItemBox.getValue() == null ? null : receiveItemBox.getValue().getItemId();

        try {
            List<SupplyItem> allItems = inventoryService.getAllItems(account);
            List<SupplyItem> activeItems = inventoryService.getActiveItems(account);

            itemTable.setItems(FXCollections.observableArrayList(allItems));
            itemTable.refresh();

            if (keepSelectedItemId != null) {
                SupplyItem fresh = findItemById(allItems, keepSelectedItemId);
                if (fresh != null) {
                    itemTable.getSelectionModel().select(fresh);
                    selectItem(fresh);
                } else {
                    itemTable.getSelectionModel().clearSelection();
                    selectItem(null);
                }
            }

            receiveItemBox.setItems(FXCollections.observableArrayList(activeItems));
            rebindComboSelection(receiveItemBox, activeItems, keepReceiveItemId);
            updateReceiveExpiryHint(receiveItemBox.getValue());

            refreshSourceChoices();
            pendingTable.setItems(FXCollections.observableArrayList(inventoryService.getPendingDonations(account)));
            pendingTable.refresh();
        } catch (SecurityException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void refreshSourceChoices() {
        SourceChoice previous = sourceChoiceBox.getValue();
        try {
            List<SourceChoice> choices = new ArrayList<>();
            if (SOURCE_PARTNER.equals(sourceTypeBox.getValue())) {
                for (PartnerOrganization partner : inventoryService.getActivePartners(account)) {
                    choices.add(new SourceChoice(null, partner.getPartnerId(),
                            partner.getPartnerName() + " (" + partner.getPartnerType() + ")"));
                }
            } else {
                for (Account donor : inventoryService.getDonorAccounts(account)) {
                    choices.add(new SourceChoice(donor.getAccountId(), null,
                            donor.getFullName() + " <" + donor.getEmail() + ">"));
                }
            }
            sourceChoiceBox.setItems(FXCollections.observableArrayList(choices));
            if (previous != null) {
                choices.stream()
                        .filter(c -> (previous.donorId() != null && previous.donorId().equals(c.donorId()))
                                || (previous.partnerId() != null && previous.partnerId().equals(c.partnerId())))
                        .findFirst()
                        .ifPresentOrElse(sourceChoiceBox::setValue, () -> {
                            if (!choices.isEmpty()) {
                                sourceChoiceBox.setValue(choices.get(0));
                            }
                        });
            } else if (!choices.isEmpty()) {
                sourceChoiceBox.setValue(choices.get(0));
            }
        } catch (SecurityException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void selectItem(SupplyItem item) {
        selectedItem = item;
        if (item == null) {
            itemNameField.clear();
            setCategoryValue("FOOD");
            itemUnitField.clear();
            itemDescField.clear();
            itemActiveBox.setSelected(true);
            itemRequiresExpiryBox.setSelected(false);
            return;
        }
        itemNameField.setText(item.getItemName());
        setCategoryValue(item.getCategory());
        itemUnitField.setText(item.getUnit());
        itemDescField.setText(nullToEmpty(item.getDescription()));
        itemActiveBox.setSelected(item.isActive());
        itemRequiresExpiryBox.setSelected(item.requiresExpiry());
    }

    private void updateReceiveExpiryHint(SupplyItem item) {
        boolean required = item != null && item.requiresExpiry();
        receiveExpiryLabel.setText(required ? "EXPIRY DATE (REQUIRED)" : "EXPIRY DATE (OPTIONAL)");
        receiveExpiryPicker.setPromptText(required ? "yyyy-MM-dd (required)" : "yyyy-MM-dd (optional)");
    }

    private void setCategoryValue(String category) {
        String value = category == null || category.isBlank() ? "FOOD" : category;
        itemCategoryBox.setValue(value);
        itemCategoryBox.getEditor().setText(value);
    }

    private String readCategoryValue() {
        String text = itemCategoryBox.getEditor().getText();
        if (text == null || text.isBlank()) {
            return itemCategoryBox.getValue();
        }
        return text;
    }

    private void addItem() {
        try {
            SupplyItem item = new SupplyItem(
                    itemNameField.getText(),
                    readCategoryValue(),
                    itemUnitField.getText(),
                    itemDescField.getText(),
                    itemRequiresExpiryBox.isSelected()
            );
            item.setActive(itemActiveBox.isSelected());
            inventoryService.createItem(account, item);
            selectedItem = null;
            itemTable.getSelectionModel().clearSelection();
            selectItem(null);
            reload();
            onDataChanged.run();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void saveItem() {
        if (selectedItem == null) {
            UiKit.error(new IllegalArgumentException("Select a supply item first."));
            return;
        }
        try {
            SupplyItem updated = new SupplyItem(
                    selectedItem.getItemId(),
                    itemNameField.getText(),
                    readCategoryValue(),
                    itemUnitField.getText(),
                    itemDescField.getText(),
                    itemActiveBox.isSelected(),
                    itemRequiresExpiryBox.isSelected()
            );
            inventoryService.updateItem(account, updated);
            reload();
            onDataChanged.run();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void deleteItem() {
        if (selectedItem == null) {
            UiKit.error(new IllegalArgumentException("Select a supply item first."));
            return;
        }
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Delete supply item '" + selectedItem.getItemName() + "'?",
                ButtonType.OK, ButtonType.CANCEL);
        confirm.setTitle("Delete supply item");
        confirm.setHeaderText(null);
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }
        try {
            inventoryService.deleteItem(account, selectedItem.getItemId());
            selectedItem = null;
            itemTable.getSelectionModel().clearSelection();
            selectItem(null);
            reload();
            onDataChanged.run();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private DeliveryDraftLine readDeliveryDraftLine() {
        SupplyItem item = receiveItemBox.getValue();
        if (item == null) {
            throw new IllegalArgumentException("Select a supply item first.");
        }
        int qty = parsePositiveInt(receiveQtyField.getText(), "Quantity");
        String expiry = UiKit.dateText(receiveExpiryPicker);
        if (item.requiresExpiry() && expiry == null) {
            throw new IllegalArgumentException("Expiry date is required for " + item.getItemName() + ".");
        }
        return new DeliveryDraftLine(item, qty, expiry);
    }

    private void addDeliveryDraftLine() {
        try {
            DeliveryDraftLine line = readDeliveryDraftLine();
            deliveryDraftLines.add(line);
            receiveQtyField.clear();
            UiKit.clearDate(receiveExpiryPicker);
        } catch (IllegalArgumentException e) {
            UiKit.error(e);
        }
    }

    private void recordDelivery() {
        try {
            SourceChoice source = sourceChoiceBox.getValue();
            if (source == null) {
                throw new IllegalArgumentException("Select a donor or partner first.");
            }
            List<DonationItemLine> lines;
            if (deliveryDraftLines.isEmpty()
                    && receiveQtyField.getText() != null && !receiveQtyField.getText().isBlank()) {
                DeliveryDraftLine single = readDeliveryDraftLine();
                lines = List.of(new DonationItemLine(
                        single.item().getItemId(), single.quantity(), single.expiryDate()));
            } else {
                if (deliveryDraftLines.isEmpty()) {
                    throw new IllegalArgumentException("Add at least one item to the delivery.");
                }
                lines = deliveryDraftLines.stream()
                        .map(d -> new DonationItemLine(d.item().getItemId(), d.quantity(), d.expiryDate()))
                        .toList();
            }

            List<StockLot> created = inventoryService.recordDonationWithLots(
                    account,
                    source.donorId(),
                    source.partnerId(),
                    lines,
                    receiveNotesField.getText()
            );
            deliveryDraftLines.clear();
            receiveQtyField.clear();
            UiKit.clearDate(receiveExpiryPicker);
            receiveNotesField.clear();
            reload();
            onDataChanged.run();
            if (created.size() == 1) {
                StockLot lot = created.get(0);
                UiKit.info("Delivery recorded",
                        "Created stock lot #" + lot.getLotId() + " (" + lot.getQuantityReceived()
                                + " " + nullToEmpty(lot.getItemUnit()) + " of " + nullToEmpty(lot.getItemName()) + ").");
            } else {
                UiKit.info("Delivery recorded",
                        "Recorded delivery with " + created.size() + " stock lots.");
            }
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void confirmExpectedPledge() {
        DonationDelivery selected = pendingTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            UiKit.error(new IllegalArgumentException("Select an expected donor pledge first."));
            return;
        }
        try {
            List<StockLot> lots = inventoryService.receiveExpectedDonationLots(account, selected.getDonationId());
            reload();
            onDataChanged.run();
            if (lots.size() == 1) {
                StockLot lot = lots.get(0);
                UiKit.info("Pledge received",
                        "Donation #" + selected.getDonationId() + " marked RECEIVED (Lot #" + lot.getLotId()
                                + ": " + lot.getQuantityReceived() + " " + nullToEmpty(lot.getItemUnit())
                                + " of " + nullToEmpty(lot.getItemName()) + ").");
            } else {
                UiKit.info("Pledge received",
                        "Donation #" + selected.getDonationId() + " marked RECEIVED ("
                                + lots.size() + " stock lots added to inventory).");
            }
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void cancelExpectedPledge() {
        DonationDelivery selected = pendingTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            UiKit.error(new IllegalArgumentException("Select an expected donor pledge first."));
            return;
        }
        try {
            inventoryService.cancelDonorPledge(account, selected.getDonationId());
            reload();
            onDataChanged.run();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private static SupplyItem findItemById(List<SupplyItem> items, int itemId) {
        for (SupplyItem item : items) {
            if (item.getItemId() == itemId) {
                return item;
            }
        }
        return null;
    }

    private static void rebindComboSelection(ComboBox<SupplyItem> box, List<SupplyItem> items, Integer targetId) {
        if (items.isEmpty()) {
            box.setValue(null);
            return;
        }
        if (targetId != null) {
            SupplyItem match = findItemById(items, targetId);
            if (match != null) {
                box.setValue(match);
                return;
            }
        }
        box.setValue(items.get(0));
    }

    private static void addGridField(GridPane grid, int col, int row, String label, Node field) {
        grid.add(UiKit.fieldLabel(label), col, row);
        grid.add(field, col, row + 1);
    }

    private static int parsePositiveInt(String text, String fieldName) {
        try {
            int value = Integer.parseInt(text == null ? "" : text.trim());
            if (value <= 0) {
                throw new IllegalArgumentException(fieldName + " must be greater than zero.");
            }
            return value;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(fieldName + " must be a whole number.");
        }
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }
}
