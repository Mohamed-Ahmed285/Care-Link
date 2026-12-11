package com.example.carelink.controller;
import com.example.carelink.model.Account;
import com.example.carelink.model.Role;
import com.example.carelink.service.AccountService;
import com.example.carelink.ui.ViewLoader;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import java.io.IOException;
import java.sql.SQLException;

public class SignupController {
    @FXML
    private TextField fullNameField;
    @FXML
    private TextField emailField;
    @FXML
    private TextField phoneField;
    @FXML
    private PasswordField passwordField;
    @FXML
    private PasswordField confirmPasswordField;
    @FXML
    private ComboBox<Role> roleComboBox;
    @FXML
    private Label messageLabel;
    private static final String LOGIN_VIEW = "/com/example/carelink/login-view.fxml";

    private final AccountService accountService;
    private final ViewLoader viewLoader;

    public SignupController(AccountService accountService, ViewLoader viewLoader) {
        this.accountService = accountService;
        this.viewLoader = viewLoader;
    }

    @FXML
    public void initialize() {
        roleComboBox.getItems().setAll(Role.DONOR, Role.VOLUNTEER);
    }

    @FXML
    private void handleSignup() {

        String fullName = fullNameField.getText();
        String email = emailField.getText();
        String phone = phoneField.getText();
        String password = passwordField.getText();
        String confirmPassword = confirmPasswordField.getText();
        Role role = roleComboBox.getValue();

        // Check required fields
        if (fullName == null || fullName.isBlank() || email == null || email.isBlank() || password == null ||
            password.isBlank() || confirmPassword == null || confirmPassword.isBlank() || role == null) {
            showError("Please fill in all required fields.");
            return;
        }
        // Check password confirmation
        if (!password.equals(confirmPassword)) {
            showError("Passwords do not match.");
            return;
        }
        try {
            Account account = new Account(fullName, email, password, role, phone == null || phone.isBlank() ? null : phone);
            accountService.createAccount(account);
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setTitle("Registration Successful");
            alert.setHeaderText(null);
            alert.setContentText("Your account has been created successfully!");
            alert.showAndWait();
            backToLogin();

        } catch (IllegalArgumentException e) {
            showError(e.getMessage());

        } catch (SQLException e) {
            showError("Could not create your account. Please try again.");
            e.printStackTrace();
        }
    }

    @FXML
    private void backToLogin() {
        try {
            FXMLLoader loader = viewLoader.loader(LOGIN_VIEW);
            Scene scene = new Scene(loader.load());
            Stage stage = (Stage) fullNameField.getScene().getWindow();
            stage.setTitle("CareLink - Login");
            stage.setScene(scene);
            stage.centerOnScreen();
        } catch (IOException e) {
            e.printStackTrace();
            showError("Could not open the login page.");
        }
    }

    private void showError(String message) {
        messageLabel.setStyle("-fx-text-fill: #dc2626;");
        messageLabel.setText(message);
    }
}
