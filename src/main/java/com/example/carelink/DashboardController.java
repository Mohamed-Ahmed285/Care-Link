package com.example.carelink;

import com.example.carelink.controller.PartnerImportController;
import com.example.carelink.dashboard.DashboardConfig;
import com.example.carelink.dashboard.RoleDashboards;
import com.example.carelink.model.Account;
import com.example.carelink.model.AidKit;
import com.example.carelink.model.DonationDelivery;
import com.example.carelink.model.DonationStatus;
import com.example.carelink.model.InventoryReportRow;
import com.example.carelink.model.Permission;
import com.example.carelink.service.AidKitService;
import com.example.carelink.service.InventoryService;
import com.example.carelink.service.PermissionService;
import com.example.carelink.service.ReportService;
import com.example.carelink.ui.PageFactory;
import com.example.carelink.ui.UiKit;
import com.example.carelink.ui.ViewLoader;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;
import javafx.stage.Stage;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public class DashboardController {

    private static final String NAV_STYLE =
            "-fx-background-color: transparent; -fx-text-fill: #D0D9E5; -fx-font-size: 12px;"
                    + "-fx-alignment: CENTER_LEFT; -fx-padding: 9 12 9 12; -fx-background-radius: 7;"
                    + "-fx-cursor: hand;";
    private static final String NAV_SELECTED_STYLE =
            "-fx-background-color: #294C70; -fx-text-fill: #72D9C6; -fx-font-size: 12px;"
                    + "-fx-font-weight: bold; -fx-alignment: CENTER_LEFT; -fx-padding: 9 12 9 12;"
                    + "-fx-background-radius: 7;";

    private static final String PARTNER_IMPORT_VIEW = "/com/example/carelink/partner-import-view.fxml";
    private static final String LOGIN_VIEW = "/com/example/carelink/login-view.fxml";

    private final PermissionService permissionService;
    private final InventoryService inventoryService;
    private final AidKitService aidKitService;
    private final ReportService reportService;
    private final PageFactory pageFactory;
    private final ViewLoader viewLoader;

    private Account currentAccount;
    private DashboardConfig currentConfig;
    private Node homeContent;

    @FXML
    private BorderPane rootPane;
    @FXML
    private VBox navigationBox;
    @FXML
    private Label pageTitle;
    @FXML
    private Label pageDescription;
    @FXML
    private HBox cardsBox;
    @FXML
    private VBox card1;
    @FXML
    private VBox card2;
    @FXML
    private VBox card3;

    public DashboardController(PermissionService permissionService, InventoryService inventoryService,
                               AidKitService aidKitService, ReportService reportService,
                               PageFactory pageFactory, ViewLoader viewLoader) {
        this.permissionService = permissionService;
        this.inventoryService = inventoryService;
        this.aidKitService = aidKitService;
        this.reportService = reportService;
        this.pageFactory = pageFactory;
        this.viewLoader = viewLoader;
    }

    @FXML
    private void initialize() {
        homeContent = rootPane.getCenter();
    }

    public void setDashboardConfig(DashboardConfig config) {
        this.currentConfig = config;
        navigationBox.getChildren().clear();

        for (String page : pagesFor(config)) {
            Button button = new Button(page);
            button.setMaxWidth(Double.MAX_VALUE);
            button.setStyle(NAV_STYLE);
            button.setOnAction(event -> showPage(page));
            navigationBox.getChildren().add(button);
        }
        showHome();
    }

    @FXML
    private void showHome() {
        highlight(null);
        rootPane.setCenter(homeContent);
        if (currentConfig != null) {
            pageTitle.setText(currentConfig.title());
        }
        pageDescription.setText(roleSubtitle());
        setCardsVisible(true);
        refreshHomeCards();
    }

    private String roleSubtitle() {
        if (currentAccount == null) {
            return "Welcome to CareLink!";
        }
        String name = currentAccount.getFullName();
        return switch (currentAccount.getRole()) {
            case WAREHOUSE_STAFF -> "Welcome back, " + name
                    + ". Track usable stock, confirm donor pledges, and manage reusable aid kits.";
            case DONOR -> "Welcome back, " + name
                    + ". Submit donation pledges and track your contributions.";
            case COORDINATOR, VOLUNTEER -> "Welcome to CareLink!";
        };
    }

    private void refreshHomeCards() {
        if (currentAccount == null || card1 == null || card2 == null || card3 == null) {
            return;
        }
        try {
            switch (currentAccount.getRole()) {
                case WAREHOUSE_STAFF -> populateWarehouseCards();
                case DONOR -> populateDonorCards();
                case COORDINATOR, VOLUNTEER -> {
                }
            }
        } catch (SQLException e) {
            fillCard(card1, "STATUS", "Unavailable", "Could not load summary data.", null);
            fillCard(card2, "STATUS", "Unavailable", "Please open a workspace page from the sidebar.", null);
            fillCard(card3, "STATUS", "Unavailable", e.getMessage(), null);
        }
    }

    private void populateWarehouseCards() throws SQLException {
        List<InventoryReportRow> inventory = reportService.getInventoryReport(currentAccount);
        int usableUnits = inventory.stream().mapToInt(InventoryReportRow::usableQuantity).sum();
        int pendingPledges = inventoryService.getPendingDonations(currentAccount).size();
        List<AidKit> kits = aidKitService.getAllKits(currentAccount);
        long activeKits = kits.stream().filter(AidKit::isActive).count();

        fillCard(card1, "USABLE STOCK", usableUnits + " units",
                null,
                RoleDashboards.PAGE_VIEW_STOCK);
        fillCard(card2, "PENDING PLEDGES", pendingPledges + " expected",
                null,
                RoleDashboards.PAGE_MANAGE_STOCK);
        fillCard(card3, "REUSABLE AID KITS", activeKits + " active kits",
                null,
                RoleDashboards.PAGE_AID_KITS);
    }

    private void populateDonorCards() throws SQLException {
        List<DonationDelivery> donations = inventoryService.getDonationsForDonor(currentAccount);
        long expectedCount = donations.stream().filter(d -> d.getStatus() == DonationStatus.EXPECTED).count();
        long receivedCount = donations.stream().filter(d -> d.getStatus() == DonationStatus.RECEIVED).count();
        int receivedUnits = donations.stream()
                .filter(d -> d.getStatus() == DonationStatus.RECEIVED)
                .mapToInt(DonationDelivery::getTotalQuantity)
                .sum();
        int activeItems = inventoryService.getActiveItems(currentAccount).size();

        fillCard(card1, "PENDING PLEDGES", expectedCount + " expected",
                "Awaiting warehouse receipt",
                RoleDashboards.PAGE_MY_DONATIONS);
        fillCard(card2, "RECEIVED DONATIONS", receivedCount + " received",
                receivedUnits + " total unit(s) received",
                RoleDashboards.PAGE_DONATION_HISTORY);
        fillCard(card3, "CATALOG ITEMS", activeItems + " active items",
                "Click to submit a new donation pledge",
                RoleDashboards.PAGE_MAKE_DONATION);
    }

    private void fillCard(VBox card, String eyebrow, String metric, String detail, String targetPage) {
        card.setAlignment(Pos.CENTER);

        Label eyebrowLabel = new Label(eyebrow);
        eyebrowLabel.setStyle("-fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: " + UiKit.BLUE + ";");

        Label metricLabel = new Label(metric);
        metricLabel.setMaxWidth(Double.MAX_VALUE);
        metricLabel.setAlignment(Pos.CENTER);
        metricLabel.setStyle("-fx-font-size: 24px; -fx-font-weight: bold; -fx-text-fill: " + UiKit.NAVY + ";");

        if (detail != null && !detail.isBlank()) {
            Label detailLabel = new Label(detail);
            detailLabel.setWrapText(true);
            detailLabel.setTextAlignment(TextAlignment.CENTER);
            detailLabel.setStyle("-fx-font-size: 12px; -fx-text-fill: " + UiKit.MUTED + ";");
            card.getChildren().setAll(eyebrowLabel, metricLabel, detailLabel);
        } else {
            card.getChildren().setAll(eyebrowLabel, metricLabel);
        }
        if (targetPage != null) {
            card.setStyle(card.getStyle() + " -fx-cursor: hand;");
            card.setOnMouseClicked(event -> showPage(targetPage));
        } else {
            card.setOnMouseClicked(null);
        }
    }

    private void setCardsVisible(boolean visible) {
        if (cardsBox != null) {
            cardsBox.setVisible(visible);
            cardsBox.setManaged(visible);
        }
    }

    private List<String> pagesFor(DashboardConfig config) {
        List<String> pages = new ArrayList<>(config.pages());
        try {
            Set<Permission> permissions = permissionService.getPermissions(currentAccount);
            addIf(pages, permissions.contains(Permission.INTAKE), RoleDashboards.PAGE_IMPORT);
            addIf(pages, permissions.contains(Permission.INTAKE) || permissions.contains(Permission.REVIEW),
                    RoleDashboards.PAGE_REQUESTS);
            addIf(pages, permissions.contains(Permission.DISPATCH), RoleDashboards.PAGE_DELIVERIES);
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return pages;
    }

    private void addIf(List<String> pages, boolean condition, String page) {
        if (condition && !pages.contains(page)) {
            pages.add(page);
        }
    }

    public void showPage(String page) {
        highlight(page);
        if (RoleDashboards.PAGE_IMPORT.equals(page)) {
            // This page is an FXML view with its own controller, so it is not built by the PageFactory.
            openPartnerImportPage();
            return;
        }
        Optional<Node> content = pageFactory.create(page, currentAccount);
        if (content.isPresent()) {
            rootPane.setCenter(content.get());
        } else {
            // Pages owned by other teammates are still placeholders.
            rootPane.setCenter(homeContent);
            pageTitle.setText(page);
            pageDescription.setText(page + " page is ready.");
            setCardsVisible(false);
        }
    }

    private void highlight(String page) {
        for (Node node : navigationBox.getChildren()) {
            if (node instanceof Button button) {
                button.setStyle(page != null && button.getText().equals(page) ? NAV_SELECTED_STYLE : NAV_STYLE);
            }
        }
    }

    private void openPartnerImportPage() {
        try {
            FXMLLoader loader = viewLoader.loader(PARTNER_IMPORT_VIEW);
            Node content = loader.load();
            PartnerImportController controller = loader.getController();
            controller.setCurrentAccount(currentAccount);
            rootPane.setCenter(content);
        } catch (IOException e) {
            e.printStackTrace();
            rootPane.setCenter(homeContent);
            pageDescription.setText("Could not open Partner Data Import page.");
        }
    }

    @FXML
    private void handleLogout() {
        currentAccount = null;
        try {
            FXMLLoader loader = viewLoader.loader(LOGIN_VIEW);
            Scene scene = new Scene(loader.load());
            Stage stage = (Stage) rootPane.getScene().getWindow();
            stage.setTitle("CareLink - Login");
            stage.setScene(scene);
            stage.centerOnScreen();
        } catch (IOException e) {
            UiKit.error(e);
        }
    }

    public void setCurrentAccount(Account account) {
        this.currentAccount = account;
    }

    public Account getCurrentAccount() {
        return currentAccount;
    }
}
