package com.example.carelink.ui;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Control;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.util.StringConverter;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.function.Function;

/** Small helpers so every screen has the same look and the same error handling. */
public final class UiKit {

    public static final String NAVY = "#17263C";
    public static final String BLUE = "#3778D4";
    public static final String TEAL = "#5ED1BF";
    public static final String LIGHT = "#F3F6FB";
    public static final String MUTED = "#53647B";

    private UiKit() {
    }


    public static ScrollPane page(String eyebrow, String title, String subtitle, Node... body) {
        Label eyebrowLabel = new Label(eyebrow);
        eyebrowLabel.setStyle("-fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: " + TEAL + ";");
        Label titleLabel = new Label(title);
        titleLabel.setStyle("-fx-font-size: 28px; -fx-font-weight: bold; -fx-text-fill: #FFFFFF;");
        Label subtitleLabel = new Label(subtitle);
        subtitleLabel.setWrapText(true);
        subtitleLabel.setStyle("-fx-font-size: 13px; -fx-text-fill: #D0D9E5;");
        VBox header = new VBox(8, eyebrowLabel, titleLabel, subtitleLabel);
        header.setPadding(new Insets(20, 24, 20, 24));
        header.setStyle("-fx-background-color: linear-gradient(to right, #1B304B, #294C70); "
                + "-fx-background-radius: 12;");

        VBox content = new VBox(16, header);
        content.getChildren().addAll(body);
        content.setPadding(new Insets(20, 26, 20, 26));
        content.setStyle("-fx-background-color: " + LIGHT + ";");

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background: " + LIGHT + "; -fx-background-color: " + LIGHT + ";");
        scroll.getStylesheets().add(UiKit.class.getResource(
                "/com/example/carelink/carelink-theme.css").toExternalForm());
        return scroll;
    }

    public static VBox card(String heading, Node... children) {
        Label label = new Label(heading.toUpperCase());
        label.setStyle("-fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: " + BLUE + ";");
        VBox box = new VBox(12, label);
        box.getChildren().addAll(children);
        box.setPadding(new Insets(18, 22, 18, 22));
        box.setStyle("-fx-background-color: #FFFFFF; -fx-background-radius: 10; -fx-border-color: #E3EAF2; "
                + "-fx-border-radius: 10; -fx-effect: dropshadow(gaussian, rgba(28, 48, 75, 0.06), 10, 0, 0, 2);");
        return box;
    }

    public static Button primary(String text) {
        Button button = new Button(text);
        button.getStyleClass().add("primary-button");
        return button;
    }

    public static Button secondary(String text) {
        Button button = new Button(text);
        return button;
    }

    public static Label fieldLabel(String text) {
        Label label = new Label(text.toUpperCase());
        label.setStyle("-fx-font-size: 10px; -fx-font-weight: bold; -fx-text-fill: " + MUTED + ";");
        return label;
    }

    public static <T> TableColumn<T, String> column(String title, double width, Function<T, String> value) {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(cell ->
                new javafx.beans.property.SimpleStringProperty(String.valueOf(value.apply(cell.getValue()))));
        return column;
    }

    /** Builds a table column whose cell text wraps cleanly onto multiple lines instead of truncating. */
    public static <T> TableColumn<T, String> wrappedColumn(String title, double width, Function<T, String> value) {
        TableColumn<T, String> column = column(title, width, value);
        column.setCellFactory(col -> new TableCell<>() {
            private final Text text = new Text();

            {
                text.wrappingWidthProperty().bind(col.widthProperty().subtract(16));
                text.fillProperty().bind(textFillProperty());
                setPrefHeight(Control.USE_COMPUTED_SIZE);
            }

            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                } else {
                    text.setText(item);
                    setGraphic(text);
                    setText(null);
                }
            }
        });
        return column;
    }

    /** Formats multi-item pledge notes onto separate lines for readable table display. */
    public static String formatPledgeDisplay(String notes) {
        if (notes == null || notes.isBlank()) {
            return "";
        }
        return notes.replace("; ", "\n");
    }

    /** Makes a table's columns share the available width instead of scrolling sideways. */
    public static void fit(javafx.scene.control.TableView<?> table) {
        table.setColumnResizePolicy(javafx.scene.control.TableView.CONSTRAINED_RESIZE_POLICY);
    }

    public static String yesNo(boolean value) {
        return value ? "Yes" : "No";
    }

    public static DatePicker datePicker(String prompt) {
        DatePicker picker = new DatePicker();
        picker.setPromptText(prompt);
        picker.setEditable(true);
        picker.setConverter(new StringConverter<>() {
            @Override
            public String toString(LocalDate date) {
                return date == null ? "" : date.toString();
            }

            @Override
            public LocalDate fromString(String text) {
                if (text == null || text.isBlank()) {
                    return null;
                }
                try {
                    return LocalDate.parse(text.trim());
                } catch (DateTimeParseException e) {
                    return null;
                }
            }
        });
        return picker;
    }

    public static String dateText(DatePicker picker) {
        String text = picker.getEditor().getText();
        if (text == null || text.isBlank()) {
            picker.setValue(null);
            return null;
        }
        try {
            LocalDate parsed = LocalDate.parse(text.trim());
            picker.setValue(parsed);
            return parsed.toString();
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid expiry date. Use yyyy-MM-dd.");
        }
    }

    public static void clearDate(DatePicker picker) {
        picker.setValue(null);
        picker.getEditor().clear();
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
        alert.getDialogPane().getStylesheets().add(UiKit.class.getResource(
                "/com/example/carelink/carelink-theme.css").toExternalForm());
        alert.showAndWait();
    }
}
