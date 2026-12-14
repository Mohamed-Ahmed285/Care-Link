package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.service.InventoryService;
import javafx.scene.Node;

/** Warehouse Staff view: stock levels and lot batches. */
public class ViewStockPage {

    private final Account account;
    private final InventoryService inventoryService;

    public ViewStockPage(Account account, InventoryService inventoryService) {
        this.account = account;
        this.inventoryService = inventoryService;
    }

    public Node build() {
        StockOverviewPanel panel = new StockOverviewPanel(account, inventoryService);
        return UiKit.page("WAREHOUSE", "View Stock",
                "Inspect current inventory totals, active reservations, usable stock, and lot expiration batches. "
                        + "Past-date lots are expired automatically.",
                panel);
    }
}
