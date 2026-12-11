package com.example.carelink.ui;

import com.example.carelink.model.Account;
import com.example.carelink.model.Volunteer;
import com.example.carelink.service.AvailabilityService;
import com.example.carelink.service.VolunteerService;
import javafx.scene.Node;
import javafx.scene.control.Label;

import java.sql.SQLException;
import java.util.Optional;

/** "My Availability" for a logged-in volunteer. */
public class AvailabilityPage {

    private final Account account;
    private final VolunteerService volunteerService;
    private final AvailabilityService availabilityService;

    public AvailabilityPage(Account account, VolunteerService volunteerService, AvailabilityService availabilityService) {
        this.account = account;
        this.volunteerService = volunteerService;
        this.availabilityService = availabilityService;
    }

    public Node build() {
        AvailabilityPanel panel = new AvailabilityPanel(account, availabilityService);
        Node card;
        try {
            Optional<Volunteer> profile =
                    volunteerService.getVolunteerByAccountId(account, account.getAccountId());
            if (profile.isPresent()) {
                panel.setVolunteer(profile.get());
                card = UiKit.card("My time slots", panel);
            } else {
                card = UiKit.card("No volunteer profile", new Label(
                        "Your account has no volunteer profile yet. Ask a coordinator to register you."));
            }
        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            card = UiKit.card("Could not load your profile", new Label(String.valueOf(e.getMessage())));
        }
        return UiKit.page("VOLUNTEER", "My Availability",
                "Tell dispatch when you can help. Times use the format yyyy-MM-dd HH:mm.", card);
    }
}
