package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.AvailabilitySlot;
import com.example.carelink.model.AvailabilityStatus;
import com.example.carelink.model.Volunteer;
import com.example.carelink.service.AvailabilityService;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.sql.SQLException;

/** Availability slots of one volunteer. Used by "My Availability" and by the coordinator's Volunteers page. */
public class AvailabilityPanel extends VBox {

    private final Account account;
    private final AvailabilityService service;
    private final TableView<AvailabilitySlot> table = new TableView<>();
    private final TextField startField = new TextField();
    private final TextField endField = new TextField();
    private final ComboBox<AvailabilityStatus> statusBox = new ComboBox<>();
    private final Label heading = new Label("Select a volunteer");
    private Volunteer volunteer;

    public AvailabilityPanel(Account account, AvailabilityService service) {
        super(12);
        this.account = account;
        this.service = service;

        heading.setStyle("-fx-font-size: 15px; -fx-font-weight: bold; -fx-text-fill: " + UiKit.DARK + ";");
        table.getColumns().addAll(
                UiKit.<AvailabilitySlot>column("ID", 50, s -> String.valueOf(s.getAvailabilityId())),
                UiKit.<AvailabilitySlot>column("Start", 150, AvailabilitySlot::getStartTime),
                UiKit.<AvailabilitySlot>column("End", 150, AvailabilitySlot::getEndTime),
                UiKit.<AvailabilitySlot>column("Status", 120, s -> s.getStatus().name()));
        UiKit.fit(table);
        table.setPrefHeight(170);

        startField.setPromptText("yyyy-MM-dd HH:mm");
        endField.setPromptText("yyyy-MM-dd HH:mm");
        statusBox.setItems(FXCollections.observableArrayList(
                AvailabilityStatus.AVAILABLE, AvailabilityStatus.UNAVAILABLE));
        statusBox.setValue(AvailabilityStatus.AVAILABLE);

        Button add = UiKit.primary("Add slot");
        Button toggle = UiKit.secondary("Toggle available / unavailable");
        Button delete = UiKit.secondary("Remove selected");
        add.setOnAction(e -> add());
        toggle.setOnAction(e -> toggle());
        delete.setOnAction(e -> delete());

        HBox form = new HBox(10, new VBox(4, UiKit.fieldLabel("Start"), startField),
                new VBox(4, UiKit.fieldLabel("End"), endField),
                new VBox(4, UiKit.fieldLabel("Status"), statusBox));
        form.setAlignment(Pos.BOTTOM_LEFT);
        getChildren().addAll(heading, table, form, new HBox(10, add, toggle, delete));
        setVolunteer(null);
    }

    public void setVolunteer(Volunteer volunteer) {
        this.volunteer = volunteer;
        setDisable(volunteer == null);
        heading.setText(volunteer == null ? "Select a volunteer to see their availability"
                : "Availability of " + (volunteer.getFullName() == null ? "volunteer #" + volunteer.getVolunteerId()
                : volunteer.getFullName()));
        reload();
    }

    private void reload() {
        if (volunteer == null) {
            table.getItems().clear();
            return;
        }
        try {
            table.setItems(FXCollections.observableArrayList(
                    service.getAvailabilityByVolunteer(account, volunteer.getVolunteerId())));
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void add() {
        try {
            service.addAvailability(account, new AvailabilitySlot(volunteer.getVolunteerId(),
                    startField.getText() == null ? null : startField.getText().trim(),
                    endField.getText() == null ? null : endField.getText().trim(), statusBox.getValue()));
            startField.clear();
            endField.clear();
            reload();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void toggle() {
        AvailabilitySlot slot = table.getSelectionModel().getSelectedItem();
        if (slot == null) {
            UiKit.error(new IllegalArgumentException("Select a slot first."));
            return;
        }
        try {
            service.updateStatus(account, slot.getAvailabilityId(),
                    slot.getStatus() == AvailabilityStatus.AVAILABLE
                            ? AvailabilityStatus.UNAVAILABLE : AvailabilityStatus.AVAILABLE);
            reload();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }

    private void delete() {
        AvailabilitySlot slot = table.getSelectionModel().getSelectedItem();
        if (slot == null) {
            UiKit.error(new IllegalArgumentException("Select a slot first."));
            return;
        }
        try {
            service.deleteAvailability(account, slot.getAvailabilityId());
            reload();
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }
}
