package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.service.AidKitService;
import com.example.carelink.service.InventoryService;
import javafx.scene.Node;

/** Warehouse Staff view: configurable Aid Kits using the Composite pattern. */
public class AidKitsPage {

    private final Account account;
    private final AidKitService aidKitService;
    private final InventoryService inventoryService;

    public AidKitsPage(Account account, AidKitService aidKitService, InventoryService inventoryService) {
        this.account = account;
        this.aidKitService = aidKitService;
        this.inventoryService = inventoryService;
    }

    public Node build() {
        AidKitsPanel panel = new AidKitsPanel(account, aidKitService, inventoryService);
        return UiKit.page("AID KITS", "Configurable Aid Kits",
                "Assemble reusable aid kits from individual supply items and nested sub-kits. "
                        + "Editing a sub-kit updates every parent kit preview automatically.",
                panel);
    }
}
