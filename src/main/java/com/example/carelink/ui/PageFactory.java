package com.example.carelink.ui;

import com.example.carelink.dashboard.RoleDashboards;
import com.example.carelink.model.Account;
import com.example.carelink.service.AccountService;
import com.example.carelink.service.AidKitService;
import com.example.carelink.service.AllocationService;
import com.example.carelink.service.AssistanceRequestService;
import com.example.carelink.service.AvailabilityService;
import com.example.carelink.service.DeliveryService;
import com.example.carelink.service.DispatchCommandExecutor;
import com.example.carelink.service.DispatchService;
import com.example.carelink.service.InventoryService;
import com.example.carelink.service.PartnerInbox;
import com.example.carelink.service.PartnerService;
import com.example.carelink.service.PermissionService;
import com.example.carelink.service.ReportService;
import com.example.carelink.service.RequestStatusView;
import com.example.carelink.service.ShortageAlertPanel;
import com.example.carelink.service.VolunteerService;
import javafx.scene.Node;

import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

public class PageFactory {

    private final Map<String, Function<Account, Node>> pages;

    public PageFactory(AccountService accountService, PermissionService permissionService,
                       PartnerService partnerService, VolunteerService volunteerService,
                       AvailabilityService availabilityService, InventoryService inventoryService,
                       AidKitService aidKitService, ReportService reportService,
                       AssistanceRequestService requestService, AllocationService allocationService,
                       DeliveryService deliveryService, DispatchService dispatchService,
                       DispatchCommandExecutor dispatchCommandExecutor, PartnerInbox partnerInbox,
                       RequestStatusView requestStatusView, ShortageAlertPanel shortageAlertPanel) {
        this.pages = Map.ofEntries(
                Map.entry(RoleDashboards.PAGE_ACCOUNTS,
                        account -> new AccountsPage(account, accountService, permissionService).build()),
                Map.entry(RoleDashboards.PAGE_PARTNERS,
                        account -> new PartnersPage(account, partnerService).build()),
                Map.entry(RoleDashboards.PAGE_VOLUNTEERS,
                        account -> new VolunteersPage(account, volunteerService, availabilityService).build()),
                Map.entry(RoleDashboards.PAGE_AVAILABILITY,
                        account -> new AvailabilityPage(account, volunteerService, availabilityService).build()),
                Map.entry(RoleDashboards.PAGE_VIEW_STOCK,
                        account -> new ViewStockPage(account, inventoryService).build()),
                Map.entry(RoleDashboards.PAGE_MANAGE_STOCK,
                        account -> new ManageStockPage(account, inventoryService).build()),
                Map.entry(RoleDashboards.PAGE_AID_KITS,
                        account -> new AidKitsPage(account, aidKitService, inventoryService).build()),
                Map.entry(RoleDashboards.PAGE_RESERVATIONS,
                        account -> new ReservationsPage(account, allocationService, permissionService).build()),
                Map.entry(RoleDashboards.PAGE_INVENTORY,
                        account -> new InventoryPage(account, inventoryService, aidKitService).build()),
                Map.entry(RoleDashboards.PAGE_REPORTS,
                        account -> new ReportsPage(account, reportService).build()),
                Map.entry(RoleDashboards.PAGE_REQUESTS,
                        account -> new RequestsPage(account, requestService, allocationService,
                                permissionService).build()),
                Map.entry(RoleDashboards.PAGE_DELIVERIES,
                        account -> new DeliveriesPage(account, deliveryService, dispatchService,
                                dispatchCommandExecutor, availabilityService, allocationService,
                                partnerService, partnerInbox, requestStatusView, shortageAlertPanel).build()),
                Map.entry(RoleDashboards.PAGE_MAKE_DONATION,
                        account -> new MakeDonationPage(account, inventoryService).build()),
                Map.entry(RoleDashboards.PAGE_MY_DONATIONS,
                        account -> new MyDonationsPage(account, inventoryService).build()),
                Map.entry(RoleDashboards.PAGE_DONATION_HISTORY,
                        account -> new DonationHistoryPage(account, inventoryService).build())
        );
    }
    public Optional<Node> create(String page, Account account) {
        Function<Account, Node> builder = pages.get(page);
        return builder == null ? Optional.empty() : Optional.of(builder.apply(account));
    }
}
