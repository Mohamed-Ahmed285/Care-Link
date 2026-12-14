package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.AidKit;
import com.example.carelink.model.KitComponentEntry;
import com.example.carelink.model.SupplyItem;
import com.example.carelink.service.AidKitService;
import com.example.carelink.service.InventoryService;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Manages reusable AidKit definitions (GoF Composite pattern) and previews recursive SKU totals.
 */
public class AidKitsPanel extends VBox {

    private record ExpandedItemRow(String itemName, String unit, int quantityPerKit, int usableStock) {
    }

    private final Account account;
    private final AidKitService aidKitService;
    private final InventoryService inventoryService;
    private final Runnable onDataChanged;

    private final TableView<AidKit> kitTable = new TableView<>();
    private final Map<Integer, Integer> maxBuildableByKit = new HashMap<>();
    private final TextField kitNameField = new TextField();
    private final TextField kitDescField = new TextField();
    private final CheckBox kitActiveBox = new CheckBox("Active");
    private AidKit selectedKit;

    private final TableView<KitComponentEntry> componentTable = new TableView<>();
    private final ComboBox<SupplyItem> addItemBox = new ComboBox<>();
    private final TextField addItemQtyField = new TextField("1");
    private final ComboBox<AidKit> addSubKitBox = new ComboBox<>();
    private final TextField addSubKitQtyField = new TextField("1");
    private final Label selectedComponentLabel = new Label("Select a component above to edit or remove.");
    private final TextField editQtyField = new TextField();
    private final Button updateQtyBtn = UiKit.primary("Update quantity");
    private final Button removeBtn = UiKit.secondary("Remove component");

    private final Label assemblableLabel = new Label("Select a kit to preview recursive contents.");
    private final TextArea treePreviewArea = new TextArea();
    private final TableView<ExpandedItemRow> expandedTable = new TableView<>();

    public AidKitsPanel(Account account, AidKitService aidKitService, InventoryService inventoryService) {
        this(account, aidKitService, inventoryService, () -> {});
    }

    public AidKitsPanel(Account account, AidKitService aidKitService, InventoryService inventoryService,
                        Runnable onDataChanged) {
        super(18);
        this.account = account;
        this.aidKitService = aidKitService;
        this.inventoryService = inventoryService;
        this.onDataChanged = onDataChanged == null ? () -> {} : onDataChanged;

        getChildren().addAll(
                buildKitsCard(),
                buildComponentsCard(),
                buildPreviewCard()
        );
        reload();
    }

    private Node buildKitsCard() {
        kitTable.getColumns().addAll(
                UiKit.<AidKit>column("ID", 45, k -> String.valueOf(k.getKitId())),
                UiKit.<AidKit>column("Kit Name", 170, AidKit::getKitName),
                UiKit.<AidKit>column("Direct Parts", 90, k -> String.valueOf(k.getEntries().size())),
                UiKit.<AidKit>column("Total Units", 85, k -> String.valueOf(k.getTotalUnitCount(1))),
                UiKit.<AidKit>column("Max Buildable", 100,
                        k -> String.valueOf(maxBuildableByKit.getOrDefault(k.getKitId(), 0))),
                UiKit.<AidKit>column("Active", 60, k -> UiKit.yesNo(k.isActive())),
                UiKit.<AidKit>column("Description", 200, k -> k.getDescription() == null ? "" : k.getDescription())
        );
        UiKit.fit(kitTable);
        kitTable.setPrefHeight(175);
        kitTable.getSelectionModel().selectedItemProperty().addListener((obs, old, kit) -> selectKit(kit));

        kitActiveBox.setSelected(true);
        HBox formRow = new HBox(12,
                new VBox(4, UiKit.fieldLabel("Kit name"), kitNameField),
                new VBox(4, UiKit.fieldLabel("Description"), kitDescField)
        );
        HBox.setHgrow(formRow.getChildren().get(1), Priority.ALWAYS);
        kitDescField.setMaxWidth(Double.MAX_VALUE);

        Button createBtn = UiKit.primary("Create kit");
        Button saveBtn = UiKit.primary("Save changes");
        Button deleteBtn = new Button("Delete kit");
        deleteBtn.setStyle("-fx-background-color: #F8E6E4; -fx-text-fill: #9E2F26; "
                + "-fx-font-weight: bold; -fx-background-radius: 5; -fx-padding: 9 18 9 18; -fx-cursor: hand;");
        Button clearBtn = UiKit.secondary("Clear form");
        createBtn.setOnAction(e -> createKit());
        saveBtn.setOnAction(e -> saveKit());
        deleteBtn.setOnAction(e -> deleteKit());
        clearBtn.setOnAction(e -> {
            kitTable.getSelectionModel().clearSelection();
            selectKit(null);
        });

        return UiKit.card("Aid kits (Composite definitions)", kitTable, formRow, kitActiveBox,
                new HBox(10, createBtn, saveBtn, deleteBtn, clearBtn));
    }

    private Node buildComponentsCard() {
        componentTable.getColumns().addAll(
                UiKit.<KitComponentEntry>column("ID", 50, c -> String.valueOf(c.componentId())),
                UiKit.<KitComponentEntry>column("Kind", 85, c -> c.component().isKit() ? "SUB-KIT" : "ITEM"),
                UiKit.<KitComponentEntry>column("Component Name", 240, c -> c.component().getName()),
                UiKit.<KitComponentEntry>column("Quantity", 90, c -> String.valueOf(c.quantity()))
        );
        UiKit.fit(componentTable);
        componentTable.setPrefHeight(160);
        componentTable.getSelectionModel().selectedItemProperty()
                .addListener((obs, old, entry) -> selectComponent(entry));

        editQtyField.setPrefWidth(90);
        editQtyField.setPromptText("Qty");
        updateQtyBtn.setOnAction(e -> updateComponentQty());
        removeBtn.setOnAction(e -> removeComponent());
        selectedComponentLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: " + UiKit.MUTED + ";");
        selectComponent(null);

        HBox editRow = new HBox(10,
                new VBox(4, UiKit.fieldLabel("New quantity"), editQtyField),
                updateQtyBtn,
                removeBtn
        );
        editRow.setAlignment(Pos.BOTTOM_LEFT);
        VBox editBox = subBox("EDIT SELECTED COMPONENT", selectedComponentLabel, editRow);

        addItemBox.setMaxWidth(Double.MAX_VALUE);
        addSubKitBox.setMaxWidth(Double.MAX_VALUE);
        addSubKitBox.setPromptText("Select a sub-kit");
        addItemQtyField.setMaxWidth(Double.MAX_VALUE);
        addSubKitQtyField.setMaxWidth(Double.MAX_VALUE);

        Button addItemBtn = UiKit.primary("Add item");
        addItemBtn.setMaxWidth(Double.MAX_VALUE);
        addItemBtn.setOnAction(e -> addItemComponent());

        Button addSubKitBtn = UiKit.primary("Add sub-kit");
        addSubKitBtn.setMaxWidth(Double.MAX_VALUE);
        addSubKitBtn.setOnAction(e -> addSubKitComponent());

        GridPane addGrid = new GridPane();
        addGrid.setHgap(12);
        addGrid.setVgap(10);

        ColumnConstraints col0 = new ColumnConstraints();
        col0.setMinWidth(220);
        col0.setHgrow(Priority.ALWAYS);
        ColumnConstraints col1 = new ColumnConstraints();
        col1.setPrefWidth(80);
        col1.setMinWidth(70);
        ColumnConstraints col2 = new ColumnConstraints();
        col2.setPrefWidth(130);
        col2.setMinWidth(120);
        addGrid.getColumnConstraints().addAll(col0, col1, col2);

        VBox itemField = new VBox(4, UiKit.fieldLabel("Supply item"), addItemBox);
        VBox itemQty = new VBox(4, UiKit.fieldLabel("Qty"), addItemQtyField);
        VBox subKitField = new VBox(4, UiKit.fieldLabel("Reusable sub-kit"), addSubKitBox);
        VBox subKitQty = new VBox(4, UiKit.fieldLabel("Qty"), addSubKitQtyField);

        addGrid.add(itemField, 0, 0);
        addGrid.add(itemQty, 1, 0);
        addGrid.add(addItemBtn, 2, 0);
        addGrid.add(subKitField, 0, 1);
        addGrid.add(subKitQty, 1, 1);
        addGrid.add(addSubKitBtn, 2, 1);
        for (Node n : new Node[]{itemField, itemQty, addItemBtn, subKitField, subKitQty, addSubKitBtn}) {
            GridPane.setValignment(n, VPos.BOTTOM);
        }
        VBox addBox = subBox("ADD COMPONENT TO KIT", addGrid);

        return UiKit.card("Kit components (edit or add items / nested sub-kits)",
                componentTable, editBox, addBox);
    }

    private static VBox subBox(String heading, Node... children) {
        Label label = new Label(heading);
        label.setStyle("-fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: " + UiKit.BLUE + ";");
        VBox box = new VBox(10, label);
        box.getChildren().addAll(children);
        box.setPadding(new Insets(12, 14, 12, 14));
        box.setStyle("-fx-background-color: #F8FAFD; -fx-background-radius: 6; "
                + "-fx-border-color: #E3EAF2; -fx-border-radius: 6;");
        return box;
    }

    private void selectComponent(KitComponentEntry entry) {
        boolean hasSelection = entry != null;
        editQtyField.setDisable(!hasSelection);
        updateQtyBtn.setDisable(!hasSelection);
        removeBtn.setDisable(!hasSelection);
        if (!hasSelection) {
            editQtyField.clear();
            selectedComponentLabel.setText("Select a component above to edit or remove.");
            return;
        }
        String kind = entry.component().isKit() ? "SUB-KIT" : "ITEM";
        selectedComponentLabel.setText("Selected: " + entry.component().getName() + " (" + kind + ")");
        editQtyField.setText(String.valueOf(entry.quantity()));
    }

    private Node buildPreviewCard() {
        assemblableLabel.setStyle("-fx-font-size: 13px; -fx-font-weight: bold; -fx-text-fill: " + UiKit.NAVY + ";");

        treePreviewArea.setEditable(false);
        treePreviewArea.setPrefHeight(140);
        treePreviewArea.setStyle("-fx-control-inner-background: #F8FAFD; -fx-font-family: 'Consolas', 'Monospaced'; -fx-font-size: 12px;");

        expandedTable.getColumns().addAll(
                UiKit.<ExpandedItemRow>column("Supply Item", 190, ExpandedItemRow::itemName),
                UiKit.<ExpandedItemRow>column("Unit", 85, ExpandedItemRow::unit),
                UiKit.<ExpandedItemRow>column("Required per Kit", 120, r -> String.valueOf(r.quantityPerKit())),
                UiKit.<ExpandedItemRow>column("Usable Stock", 110, r -> String.valueOf(r.usableStock()))
        );
        UiKit.fit(expandedTable);
        expandedTable.setPrefHeight(165);

        return UiKit.card("Live composite expansion preview",
                assemblableLabel, treePreviewArea, expandedTable);
    }

    public void reload() {
        Integer keepKitId = selectedKit == null ? null : selectedKit.getKitId();
        Integer keepItemId = addItemBox.getValue() == null ? null : addItemBox.getValue().getItemId();
        Integer keepSubKitId = addSubKitBox.getValue() == null ? null : addSubKitBox.getValue().getKitId();

        try {
            List<AidKit> kits = aidKitService.getAllKits(account);
            List<SupplyItem> activeItems = inventoryService.getActiveItems(account);
            List<AidKit> activeKits = kits.stream().filter(AidKit::isActive).toList();
            Map<Integer, Integer> usableByItem = inventoryService.getUsableStockByItem();

            maxBuildableByKit.clear();
            for (AidKit kit : kits) {
                maxBuildableByKit.put(kit.getKitId(),
                        aidKitService.calculateMaxAssemblableKits(kit, usableByItem));
            }
            kitTable.setItems(FXCollections.observableArrayList(kits));
            kitTable.refresh();

            addItemBox.setItems(FXCollections.observableArrayList(activeItems));
            if (!activeItems.isEmpty()) {
                SupplyItem matchItem = keepItemId == null ? null : activeItems.stream()
                        .filter(i -> i.getItemId() == keepItemId).findFirst().orElse(null);
                addItemBox.setValue(matchItem != null ? matchItem : activeItems.get(0));
            } else {
                addItemBox.setValue(null);
            }

            addSubKitBox.setItems(FXCollections.observableArrayList(activeKits));
            if (keepSubKitId != null) {
                AidKit matchSubKit = activeKits.stream()
                        .filter(k -> k.getKitId() == keepSubKitId).findFirst().orElse(null);
                addSubKitBox.setValue(matchSubKit);
            } else {
                addSubKitBox.setValue(null);
            }

            AidKit toSelect = null;
            if (keepKitId != null) {
                toSelect = kits.stream().filter(k -> k.getKitId() == keepKitId).findFirst().orElse(null);
            }
            if (toSelect == null && !kits.isEmpty()) {
                toSelect = kits.get(0);
            }
            if (toSelect != null) {
                kitTable.getSelectionModel().select(toSelect);
                selectKit(toSelect, usableByItem);
            } else {
                kitTable.getSelectionModel().clearSelection();
                selectKit(null, usableByItem);
            }
        } catch (SecurityException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void selectKit(AidKit kit) {
        try {
            Map<Integer, Integer> usable = kit == null ? Map.of() : inventoryService.getUsableStockByItem();
            selectKit(kit, usable);
        } catch (SQLException e) {
            UiKit.error(e);
        }
    }

    private void selectKit(AidKit kit, Map<Integer, Integer> usableByItem) {
        selectedKit = kit;
        if (kit == null) {
            kitNameField.clear();
            kitDescField.clear();
            kitActiveBox.setSelected(true);
            componentTable.getSelectionModel().clearSelection();
            componentTable.getItems().clear();
            componentTable.refresh();
            selectComponent(null);
            treePreviewArea.clear();
            expandedTable.getItems().clear();
            expandedTable.refresh();
            assemblableLabel.setText("Select a kit to preview recursive contents.");
            return;
        }
        kitNameField.setText(kit.getKitName());
        kitDescField.setText(kit.getDescription() == null ? "" : kit.getDescription());
        kitActiveBox.setSelected(kit.isActive());
        componentTable.getSelectionModel().clearSelection();
        componentTable.setItems(FXCollections.observableArrayList(kit.getEntries()));
        componentTable.refresh();
        selectComponent(null);
        treePreviewArea.setText(kit.describe(0, 1));

        Map<SupplyItem, Integer> expanded = kit.expand(1);
        List<ExpandedItemRow> rows = new ArrayList<>();
        for (Map.Entry<SupplyItem, Integer> entry : expanded.entrySet()) {
            SupplyItem item = entry.getKey();
            rows.add(new ExpandedItemRow(
                    item.getItemName(),
                    item.getUnit(),
                    entry.getValue(),
                    usableByItem.getOrDefault(item.getItemId(), 0)
            ));
        }
        expandedTable.setItems(FXCollections.observableArrayList(rows));
        expandedTable.refresh();
        int maxKits = aidKitService.calculateMaxAssemblableKits(kit, usableByItem);
        assemblableLabel.setText("Total leaf units: " + kit.getTotalUnitCount(1)
                + "   |   Assemblable complete kits from current usable stock: " + maxKits);
    }

    private void createKit() {
        try {
            AidKit created = aidKitService.createKit(account, kitNameField.getText(), kitDescField.getText());
            selectedKit = created;
            reload();
            onDataChanged.run();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void saveKit() {
        if (selectedKit == null) {
            UiKit.error(new IllegalArgumentException("Select a kit first."));
            return;
        }
        try {
            aidKitService.updateKit(account, selectedKit.getKitId(),
                    kitNameField.getText(), kitDescField.getText(), kitActiveBox.isSelected());
            reload();
            onDataChanged.run();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void deleteKit() {
        if (selectedKit == null) {
            UiKit.error(new IllegalArgumentException("Select a kit first."));
            return;
        }
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Delete aid kit '" + selectedKit.getKitName() + "'?",
                ButtonType.OK, ButtonType.CANCEL);
        confirm.setTitle("Delete aid kit");
        confirm.setHeaderText(null);
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }
        try {
            aidKitService.deleteKit(account, selectedKit.getKitId());
            selectedKit = null;
            reload();
            onDataChanged.run();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void addItemComponent() {
        if (selectedKit == null) {
            UiKit.error(new IllegalArgumentException("Select a kit first."));
            return;
        }
        try {
            SupplyItem item = addItemBox.getValue();
            if (item == null) {
                throw new IllegalArgumentException("Select a supply item.");
            }
            int qty = parsePositiveInt(addItemQtyField.getText());
            aidKitService.addItemToKit(account, selectedKit.getKitId(), item.getItemId(), qty);
            reload();
            onDataChanged.run();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void addSubKitComponent() {
        if (selectedKit == null) {
            UiKit.error(new IllegalArgumentException("Select a kit first."));
            return;
        }
        try {
            AidKit subKit = addSubKitBox.getValue();
            if (subKit == null) {
                throw new IllegalArgumentException("Select a sub-kit.");
            }
            int qty = parsePositiveInt(addSubKitQtyField.getText());
            aidKitService.addSubKitToKit(account, selectedKit.getKitId(), subKit.getKitId(), qty);
            reload();
            onDataChanged.run();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void updateComponentQty() {
        KitComponentEntry entry = componentTable.getSelectionModel().getSelectedItem();
        if (entry == null) {
            UiKit.error(new IllegalArgumentException("Select a component in the table first."));
            return;
        }
        try {
            int qty = parsePositiveInt(editQtyField.getText());
            aidKitService.updateComponentQuantity(account, entry.componentId(), qty);
            reload();
            onDataChanged.run();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void removeComponent() {
        KitComponentEntry entry = componentTable.getSelectionModel().getSelectedItem();
        if (entry == null) {
            UiKit.error(new IllegalArgumentException("Select a component in the table first."));
            return;
        }
        try {
            aidKitService.removeComponent(account, entry.componentId());
            reload();
            onDataChanged.run();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private static int parsePositiveInt(String text) {
        try {
            int value = Integer.parseInt(text == null ? "" : text.trim());
            if (value <= 0) {
                throw new IllegalArgumentException("Quantity must be greater than zero.");
            }
            return value;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Quantity must be a whole number.");
        }
    }
}
