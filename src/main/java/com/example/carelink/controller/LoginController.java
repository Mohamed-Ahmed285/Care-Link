package com.example.carelink.controller;
import com.example.carelink.DashboardController;
import com.example.carelink.dashboard.DashboardConfig;
import com.example.carelink.dashboard.RoleDashboards;
import com.example.carelink.model.Account;
import com.example.carelink.service.AccountService;
import com.example.carelink.ui.ViewLoader;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import java.io.IOException;
import java.sql.SQLException;

public class LoginController {
    @FXML
    private TextField emailField;
    @FXML
    private PasswordField passwordField;
    @FXML
    private Label errorLabel;

    private static final String DASHBOARD_VIEW = "/com/example/carelink/dashboard-view.fxml";
    private static final String SIGNUP_VIEW = "/com/example/carelink/signup-view.fxml";

    private final AccountService accountService;
    private final ViewLoader viewLoader;

    public LoginController(AccountService accountService, ViewLoader viewLoader) {
        this.accountService = accountService;
        this.viewLoader = viewLoader;
    }

    @FXML
    private void handleLogin() {
        String email = emailField.getText();
        String password = passwordField.getText();

        try {
            Account account = accountService.login(email, password);
            if (account == null) {
                errorLabel.setText("Invalid email or password.");
                return;
            }
            if (!account.isActive()) {
                errorLabel.setText("This account is inactive.");
                return;
            }
            // Select dashboard according to the user's role
            DashboardConfig dashboard = RoleDashboards.forRole(account.getRole());
            openDashboard(dashboard, account);

        } catch (IllegalArgumentException e) {
            errorLabel.setText(e.getMessage());

        } catch (SQLException | IOException e) {
            errorLabel.setText("Something went wrong. Please try again.");
            e.printStackTrace();
        }
    }



    private void openDashboard(DashboardConfig dashboard, Account account) throws IOException {
        FXMLLoader loader = viewLoader.loader(DASHBOARD_VIEW);
        Scene scene = new Scene(loader.load());
        DashboardController controller = loader.getController();
        controller.setCurrentAccount(account);
        controller.setDashboardConfig(dashboard);
        Stage stage = (Stage) emailField.getScene().getWindow();
        stage.setTitle(dashboard.title());
        stage.setScene(scene);
        stage.centerOnScreen();
    }


    @FXML
    private void openSignup() {

        try {
            FXMLLoader loader = viewLoader.loader(SIGNUP_VIEW);
            Scene scene = new Scene(loader.load());
            Stage stage = (Stage) emailField.getScene().getWindow();
            stage.setTitle("CareLink - Sign Up");
            stage.setScene(scene);
            stage.centerOnScreen();

        } catch (IOException e) {
            e.printStackTrace();
            errorLabel.setText("Could not open the signup page.");
        }
    }

}
