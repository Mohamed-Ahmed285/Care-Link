package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.service.InventoryService;
import javafx.scene.Node;

/** Warehouse Staff view: catalog management, donation intake, and expected pledge confirmation. */
public class ManageStockPage {

    private final Account account;
    private final InventoryService inventoryService;

    public ManageStockPage(Account account, InventoryService inventoryService) {
        this.account = account;
        this.inventoryService = inventoryService;
    }

    public Node build() {
        StockManagementPanel panel = new StockManagementPanel(account, inventoryService);
        return UiKit.page("WAREHOUSE", "Manage Stock",
                "Manage the supply items catalog, receive incoming donations into stock lots, and confirm expected donor pledges.",
                panel);
    }
}
