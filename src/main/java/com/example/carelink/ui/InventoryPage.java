package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.service.AidKitService;
import com.example.carelink.service.InventoryService;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** Coordinator view: combined Inventory workspace with Stock & Lots, Catalog & Donations, and Aid Kits tabs. */
public class InventoryPage {

    private static final String TAB_ACTIVE_STYLE =
            "-fx-background-color: #3778D4; -fx-text-fill: #FFFFFF"
                    + "; -fx-font-weight: bold; -fx-background-radius: 7; -fx-padding: 9 16 9 16; -fx-cursor: hand;";
    private static final String TAB_INACTIVE_STYLE =
            "-fx-background-color: #E8F0FA; -fx-text-fill: #1B2A40"
                    + "; -fx-font-weight: bold; -fx-background-radius: 7; -fx-padding: 9 16 9 16; -fx-cursor: hand;";

    private final Account account;
    private final InventoryService inventoryService;
    private final AidKitService aidKitService;

    public InventoryPage(Account account, InventoryService inventoryService, AidKitService aidKitService) {
        this.account = account;
        this.inventoryService = inventoryService;
        this.aidKitService = aidKitService;
    }

    public Node build() {
        StockOverviewPanel[] overviewRef = new StockOverviewPanel[1];
        StockManagementPanel[] managementRef = new StockManagementPanel[1];
        AidKitsPanel[] kitsRef = new AidKitsPanel[1];

        overviewRef[0] = new StockOverviewPanel(account, inventoryService, () -> {
            managementRef[0].reload();
            kitsRef[0].reload();
        });
        managementRef[0] = new StockManagementPanel(account, inventoryService, () -> {
            overviewRef[0].reload();
            kitsRef[0].reload();
        });
        kitsRef[0] = new AidKitsPanel(account, aidKitService, inventoryService, () -> {
            overviewRef[0].reload();
            managementRef[0].reload();
        });

        Label eyebrowLabel = new Label("COORDINATOR");
        eyebrowLabel.setStyle("-fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: " + UiKit.TEAL + ";");
        Label titleLabel = new Label("Inventory & Aid Kits");
        titleLabel.setStyle("-fx-font-size: 28px; -fx-font-weight: bold; -fx-text-fill: #FFFFFF;");
        Label subtitleLabel = new Label(
                "Monitor usable stock across lots, receive donations, and manage reusable aid-kit compositions.");
        subtitleLabel.setWrapText(true);
        subtitleLabel.setStyle("-fx-font-size: 13px; -fx-text-fill: #D0D9E5;");
        VBox header = new VBox(6, eyebrowLabel, titleLabel, subtitleLabel);
        header.setPadding(new Insets(18, 26, 18, 26));
        header.setStyle("-fx-background-color: linear-gradient(to right, #1B304B, #294C70); -fx-background-radius: 12;");

        Button overviewBtn = new Button("Stock & Lots");
        Button manageBtn = new Button("Catalog & Donations");
        Button kitsBtn = new Button("Aid Kits (Composite)");
        Button[] tabButtons = {overviewBtn, manageBtn, kitsBtn};
        HBox tabBar = new HBox(10, overviewBtn, manageBtn, kitsBtn);

        VBox panelContainer = new VBox();
        panelContainer.setPadding(new Insets(4, 4, 24, 0));
        panelContainer.setStyle("-fx-background-color: " + UiKit.LIGHT + ";");

        ScrollPane scroll = new ScrollPane(panelContainer);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background: " + UiKit.LIGHT + "; -fx-background-color: " + UiKit.LIGHT
                + "; -fx-border-color: transparent;");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        overviewBtn.setOnAction(e -> selectTab(overviewBtn, tabButtons, overviewRef[0], panelContainer, scroll,
                () -> overviewRef[0].reload()));
        manageBtn.setOnAction(e -> selectTab(manageBtn, tabButtons, managementRef[0], panelContainer, scroll,
                () -> managementRef[0].reload()));
        kitsBtn.setOnAction(e -> selectTab(kitsBtn, tabButtons, kitsRef[0], panelContainer, scroll,
                () -> kitsRef[0].reload()));

        selectTab(overviewBtn, tabButtons, overviewRef[0], panelContainer, scroll, () -> overviewRef[0].reload());

        VBox root = new VBox(14, header, tabBar, scroll);
        root.setPadding(new Insets(24, 38, 0, 38));
        root.setStyle("-fx-background-color: " + UiKit.LIGHT + ";");
        root.getStylesheets().add(UiKit.class.getResource("/com/example/carelink/carelink-theme.css").toExternalForm());
        return root;
    }

    private void selectTab(Button activeBtn, Button[] allButtons, Node panel,
                           VBox container, ScrollPane scroll, Runnable reloadAction) {
        for (Button btn : allButtons) {
            btn.setStyle(btn == activeBtn ? TAB_ACTIVE_STYLE : TAB_INACTIVE_STYLE);
        }
        container.getChildren().setAll(panel);
        scroll.setVvalue(0);
        reloadAction.run();
    }
}
