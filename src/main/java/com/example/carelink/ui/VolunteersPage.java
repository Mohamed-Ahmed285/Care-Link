
package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.Volunteer;
import com.example.carelink.service.AvailabilityService;
import com.example.carelink.service.VolunteerService;

import javafx.collections.FXCollections;
import javafx.scene.Node;
import javafx.scene.control.TableView;

import java.sql.SQLException;
import java.util.List;

public class VolunteersPage {

    private final Account account;
    private final VolunteerService volunteerService;
    private final TableView<Volunteer> table = new TableView<>();
    private final AvailabilityPanel availabilityPanel;

    public VolunteersPage(Account account, VolunteerService volunteerService, AvailabilityService availabilityService) {
        this.account = account;
        this.volunteerService = volunteerService;
        this.availabilityPanel = new AvailabilityPanel(account, availabilityService);
    }

    public Node build() {

        table.getColumns().addAll(
                UiKit.<Volunteer>column("ID", 50, v -> String.valueOf(v.getVolunteerId())),
                UiKit.<Volunteer>column("Name", 190, v -> v.getFullName() == null ? "" : v.getFullName()),
                UiKit.<Volunteer>column("Email", 220, v -> v.getEmail() == null ? "" : v.getEmail()),
                UiKit.<Volunteer>column("Notes", 220, v -> v.getNotes() == null ? "" : v.getNotes())
        );

        UiKit.fit(table);
        table.setPrefHeight(200);

        table.getSelectionModel().selectedItemProperty().addListener((obs, old, volunteer)
                -> availabilityPanel.setVolunteer(volunteer));
        reload();

        return UiKit.page("VOLUNTEERS", "Volunteers", "Volunteer profiles and the time slots they can be dispatched in.",
                UiKit.card("Volunteer profiles", table), UiKit.card("Availability", availabilityPanel));
    }

    private void reload() {
        try {
            List<Volunteer> volunteers = volunteerService.getAllVolunteers(account);
            table.setItems(FXCollections.observableArrayList(volunteers));
        } catch (SecurityException | SQLException e) {
            UiKit.error(e);
        }
    }
}
