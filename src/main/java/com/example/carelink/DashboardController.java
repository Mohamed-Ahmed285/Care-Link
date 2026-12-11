package com.example.carelink;

import com.example.carelink.controller.PartnerImportController;
import com.example.carelink.dashboard.DashboardConfig;
import com.example.carelink.dashboard.RoleDashboards;
import com.example.carelink.model.Account;
import com.example.carelink.model.Permission;
import com.example.carelink.service.PermissionService;
import com.example.carelink.ui.PageFactory;
import com.example.carelink.ui.ViewLoader;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public class DashboardController {

    private static final String NAV_STYLE =
            "-fx-background-color: transparent; -fx-text-fill: #F5F2E9; -fx-font-size: 13px;"
                    + "-fx-alignment: CENTER_LEFT; -fx-padding: 12 14 12 14; -fx-background-radius: 5;"
                    + "-fx-cursor: hand;";
    private static final String NAV_SELECTED_STYLE =
            "-fx-background-color: #254E49; -fx-text-fill: #E5A15D; -fx-font-size: 13px;"
                    + "-fx-font-weight: bold; -fx-alignment: CENTER_LEFT; -fx-padding: 12 14 12 14;"
                    + "-fx-background-radius: 5;";

    private static final String PARTNER_IMPORT_VIEW = "/com/example/carelink/partner-import-view.fxml";

    private final PermissionService permissionService;
    private final PageFactory pageFactory;
    private final ViewLoader viewLoader;

    private Account currentAccount;
    private Node homeContent;

    @FXML
    private BorderPane rootPane;
    @FXML
    private VBox navigationBox;
    @FXML
    private Label pageTitle;
    @FXML
    private Label pageDescription;

    public DashboardController(PermissionService permissionService, PageFactory pageFactory, ViewLoader viewLoader) {
        this.permissionService = permissionService;
        this.pageFactory = pageFactory;
        this.viewLoader = viewLoader;
    }

    @FXML
    private void initialize() {
        homeContent = rootPane.getCenter();
    }


    public void setDashboardConfig(DashboardConfig config) {
        pageTitle.setText(config.title());
        pageDescription.setText("Welcome to CareLink!");
        navigationBox.getChildren().clear();

        for (String page : pagesFor(config)) {
            Button button = new Button(page);
            button.setMaxWidth(Double.MAX_VALUE);
            button.setStyle(NAV_STYLE);
            button.setOnAction(event -> showPage(page));
            navigationBox.getChildren().add(button);
        }
    }

    private List<String> pagesFor(DashboardConfig config) {
        List<String> pages = new ArrayList<>(config.pages());
        try {
            Set<Permission> permissions = permissionService.getPermissions(currentAccount);
            addIf(pages, permissions.contains(Permission.INTAKE), RoleDashboards.PAGE_IMPORT);
            addIf(pages, permissions.contains(Permission.REVIEW), RoleDashboards.PAGE_REQUESTS);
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
        }
    }

    private void highlight(String page) {
        for (Node node : navigationBox.getChildren()) {
            if (node instanceof Button button) {
                button.setStyle(button.getText().equals(page) ? NAV_SELECTED_STYLE : NAV_STYLE);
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

    public void setCurrentAccount(Account account) {
        this.currentAccount = account;
    }
    public Account getCurrentAccount() {
        return currentAccount;
    }
}