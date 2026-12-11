package com.example.carelink.ui;

import com.example.carelink.dashboard.RoleDashboards;
import com.example.carelink.model.Account;
import com.example.carelink.service.AccountService;
import com.example.carelink.service.AvailabilityService;
import com.example.carelink.service.PartnerService;
import com.example.carelink.service.PermissionService;
import com.example.carelink.service.VolunteerService;
import javafx.scene.Node;

import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

public class PageFactory {

    private final Map<String, Function<Account, Node>> pages;

    public PageFactory(AccountService accountService, PermissionService permissionService,
                       PartnerService partnerService, VolunteerService volunteerService,
                       AvailabilityService availabilityService) {
        this.pages = Map.of(
                RoleDashboards.PAGE_ACCOUNTS,
                account -> new AccountsPage(account, accountService, permissionService).build(),
                RoleDashboards.PAGE_PARTNERS,
                account -> new PartnersPage(account, partnerService).build(),
                RoleDashboards.PAGE_VOLUNTEERS,
                account -> new VolunteersPage(account, volunteerService, availabilityService).build(),
                RoleDashboards.PAGE_AVAILABILITY,
                account -> new AvailabilityPage(account, volunteerService, availabilityService).build());
    }
    public Optional<Node> create(String page, Account account) {
        Function<Account, Node> builder = pages.get(page);
        return builder == null ? Optional.empty() : Optional.of(builder.apply(account));
    }
}