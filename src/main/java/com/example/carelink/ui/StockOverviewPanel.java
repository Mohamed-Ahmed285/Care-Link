package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.LotStatus;
import com.example.carelink.model.StockLot;
import com.example.carelink.model.SupplyItem;
import com.example.carelink.service.InventoryService;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Displays aggregated stock levels per item and detailed stock lots with expiration batches and status controls.
 */
public class StockOverviewPanel extends VBox {

    public record ItemStockSummary(String itemName, String category, String unit,
                                   int onHand, int reserved, int usable, boolean active) {
    }

    private final Account account;
    private final InventoryService inventoryService;
    private final Runnable onDataChanged;

    private final TableView<ItemStockSummary> summaryTable = new TableView<>();
    private final TableView<StockLot> lotsTable = new TableView<>();
    private final ComboBox<LotStatus> lotStatusBox = new ComboBox<>();
    private final Button updateStatusBtn = UiKit.primary("Update Lot Status");

    public StockOverviewPanel(Account account, InventoryService inventoryService) {
        this(account, inventoryService, () -> {});
    }

    public StockOverviewPanel(Account account, InventoryService inventoryService, Runnable onDataChanged) {
        super(16);
        this.account = account;
        this.inventoryService = inventoryService;
        this.onDataChanged = onDataChanged == null ? () -> {} : onDataChanged;

        summaryTable.getColumns().addAll(
                UiKit.<ItemStockSummary>column("Item", 170, ItemStockSummary::itemName),
                UiKit.<ItemStockSummary>column("Category", 110, ItemStockSummary::category),
                UiKit.<ItemStockSummary>column("Unit", 80, ItemStockSummary::unit),
                UiKit.<ItemStockSummary>column("On Hand", 85, r -> String.valueOf(r.onHand())),
                UiKit.<ItemStockSummary>column("Reserved", 85, r -> String.valueOf(r.reserved())),
                UiKit.<ItemStockSummary>column("Usable", 85, r -> String.valueOf(r.usable())),
                UiKit.<ItemStockSummary>column("Active", 65, r -> UiKit.yesNo(r.active()))
        );
        UiKit.fit(summaryTable);
        summaryTable.setPrefHeight(200);

        lotsTable.getColumns().addAll(
                UiKit.<StockLot>column("Lot ID", 55, l -> String.valueOf(l.getLotId())),
                UiKit.<StockLot>column("Item", 145, l -> l.getItemName() == null ? "" : l.getItemName()),
                UiKit.<StockLot>column("Received", 75, l -> String.valueOf(l.getQuantityReceived())),
                UiKit.<StockLot>column("On Hand", 75, l -> String.valueOf(l.getQuantityOnHand())),
                UiKit.<StockLot>column("Reserved", 75, l -> String.valueOf(l.getReservedQuantity())),
                UiKit.<StockLot>column("Usable", 70, l -> String.valueOf(l.getUsableQuantity())),
                UiKit.<StockLot>column("Expiry Date", 105, l -> l.getExpiryDate() == null ? "None" : l.getExpiryDate()),
                UiKit.<StockLot>column("Status", 95, l -> l.getStatus().name()),
                UiKit.<StockLot>column("Source", 145,
                        l -> l.getSourceName() != null && !l.getSourceName().isBlank() ? l.getSourceName() : "-")
        );
        UiKit.fit(lotsTable);
        lotsTable.setPrefHeight(240);
        lotsTable.getSelectionModel().selectedItemProperty().addListener((obs, old, lot) -> selectLot(lot));

        lotStatusBox.setItems(FXCollections.observableArrayList(LotStatus.AVAILABLE, LotStatus.DAMAGED));
        lotStatusBox.setPromptText("Select status");

        updateStatusBtn.setOnAction(e -> updateLotStatus());
        selectLot(null);

        HBox lotControls = new HBox(10, lotStatusBox, updateStatusBtn);
        lotControls.setAlignment(Pos.CENTER_LEFT);

        getChildren().addAll(
                UiKit.card("Stock summary by supply item", summaryTable),
                UiKit.card("Stock lots & expiration batches", lotsTable, lotControls)
        );
        reload();
    }

    public void reload() {
        StockLot previouslySelected = lotsTable.getSelectionModel().getSelectedItem();
        Integer keepLotId = previouslySelected == null ? null : previouslySelected.getLotId();
        try {
            List<SupplyItem> items = inventoryService.getAllItems(account);
            List<StockLot> lots = inventoryService.getAllLots(account);
            Map<Integer, Integer> usableByItem = inventoryService.getUsableStockByItem();

            Map<Integer, int[]> onHandAndReserved = new LinkedHashMap<>();
            for (StockLot lot : lots) {
                if (lot.getStatus() == LotStatus.AVAILABLE) {
                    int[] pair = onHandAndReserved.computeIfAbsent(lot.getItemId(), k -> new int[2]);
                    pair[0] += lot.getQuantityOnHand();
                    pair[1] += lot.getReservedQuantity();
                }
            }

            List<ItemStockSummary> summaries = new ArrayList<>();
            for (SupplyItem item : items) {
                int[] pair = onHandAndReserved.getOrDefault(item.getItemId(), new int[2]);
                int usable = usableByItem.getOrDefault(item.getItemId(), 0);
                summaries.add(new ItemStockSummary(
                        item.getItemName(),
                        item.getCategory(),
                        item.getUnit(),
                        pair[0],
                        pair[1],
                        usable,
                        item.isActive()
                ));
            }
            summaryTable.setItems(FXCollections.observableArrayList(summaries));
            summaryTable.refresh();
            lotsTable.setItems(FXCollections.observableArrayList(lots));
            lotsTable.refresh();
            if (keepLotId != null) {
                lots.stream().filter(l -> l.getLotId() == keepLotId).findFirst()
                        .ifPresentOrElse(l -> {
                            lotsTable.getSelectionModel().select(l);
                            selectLot(l);
                        }, () -> selectLot(null));
            } else {
                selectLot(null);
            }
        } catch (SecurityException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void selectLot(StockLot lot) {
        boolean editable = lot != null
                && (lot.getStatus() == LotStatus.AVAILABLE || lot.getStatus() == LotStatus.DAMAGED);
        lotStatusBox.setDisable(!editable);
        updateStatusBtn.setDisable(!editable);
        lotStatusBox.setValue(editable ? lot.getStatus() : null);
    }

    private void updateLotStatus() {
        StockLot selected = lotsTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            UiKit.error(new IllegalArgumentException("Select a stock lot first."));
            return;
        }
        try {
            inventoryService.updateLotStatus(account, selected.getLotId(), lotStatusBox.getValue());
            reload();
            onDataChanged.run();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }
}
