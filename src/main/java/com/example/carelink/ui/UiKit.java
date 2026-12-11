package com.example.carelink.ui;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.function.Function;

/** Small helpers so every screen has the same look and the same error handling. */
public final class UiKit {

    public static final String DARK = "#173D3B";
    public static final String CREAM = "#F5F2E9";
    public static final String AMBER = "#E5A15D";

    private UiKit() {
    }


    public static ScrollPane page(String eyebrow, String title, String subtitle, Node... body) {
        Label eyebrowLabel = new Label(eyebrow);
        eyebrowLabel.setStyle("-fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: " + AMBER + ";");
        Label titleLabel = new Label(title);
        titleLabel.setStyle("-fx-font-size: 28px; -fx-font-weight: bold; -fx-text-fill: " + CREAM + ";");
        Label subtitleLabel = new Label(subtitle);
        subtitleLabel.setWrapText(true);
        subtitleLabel.setStyle("-fx-font-size: 13px; -fx-text-fill: #C3D5CE;");
        VBox header = new VBox(10, eyebrowLabel, titleLabel, subtitleLabel);
        header.setPadding(new Insets(24, 30, 24, 30));
        header.setStyle("-fx-background-color: " + DARK + "; -fx-background-radius: 9;");

        VBox content = new VBox(22, header);
        content.getChildren().addAll(body);
        content.setPadding(new Insets(32, 38, 35, 38));
        content.setStyle("-fx-background-color: " + CREAM + ";");

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background: " + CREAM + "; -fx-background-color: " + CREAM + ";");
        return scroll;
    }

    public static VBox card(String heading, Node... children) {
        Label label = new Label(heading.toUpperCase());
        label.setStyle("-fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: #B47A42;");
        VBox box = new VBox(12, label);
        box.getChildren().addAll(children);
        box.setPadding(new Insets(20, 24, 20, 24));
        box.setStyle("-fx-background-color: white; -fx-background-radius: 8; -fx-border-color: " + AMBER
                + "; -fx-border-width: 0 0 0 4; -fx-border-radius: 8;");
        return box;
    }

    public static Button primary(String text) {
        Button button = new Button(text);
        button.setStyle("-fx-background-color: " + DARK + "; -fx-text-fill: " + CREAM
                + "; -fx-font-weight: bold; -fx-background-radius: 5; -fx-padding: 9 18 9 18; -fx-cursor: hand;");
        return button;
    }

    public static Button secondary(String text) {
        Button button = new Button(text);
        button.setStyle("-fx-background-color: #EAE6D9; -fx-text-fill: " + DARK
                + "; -fx-font-weight: bold; -fx-background-radius: 5; -fx-padding: 9 18 9 18; -fx-cursor: hand;");
        return button;
    }

    public static Label fieldLabel(String text) {
        Label label = new Label(text.toUpperCase());
        label.setStyle("-fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: #52645D;");
        return label;
    }

    public static <T> TableColumn<T, String> column(String title, double width, Function<T, String> value) {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(cell ->
                new javafx.beans.property.SimpleStringProperty(String.valueOf(value.apply(cell.getValue()))));
        return column;
    }

    /** Makes a table's columns share the available width instead of scrolling sideways. */
    public static void fit(javafx.scene.control.TableView<?> table) {
        table.setColumnResizePolicy(javafx.scene.control.TableView.CONSTRAINED_RESIZE_POLICY);
    }

    public static String yesNo(boolean value) {
        return value ? "Yes" : "No";
    }

    public static void info(String title, String message) {
        show(Alert.AlertType.INFORMATION, title, message);
    }


    public static void error(Exception e) {
        if (e instanceof SecurityException) {
            show(Alert.AlertType.ERROR, "Access denied", e.getMessage());
        } else if (e instanceof IllegalArgumentException) {
            show(Alert.AlertType.WARNING, "Please check your input", e.getMessage());
        } else if (e instanceof SQLException) {
            e.printStackTrace();
            show(Alert.AlertType.ERROR, "Database error", "Something went wrong while saving. Please try again.");
        } else {
            e.printStackTrace();
            show(Alert.AlertType.ERROR, "Error", String.valueOf(e.getMessage()));
        }
    }

    private static void show(Alert.AlertType type, String title, String message) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }
}
