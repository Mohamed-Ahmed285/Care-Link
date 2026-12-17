package com.example.carelink.dashboard;

import com.example.carelink.model.Role;

import java.util.List;

public final class RoleDashboards {

    public static final String PAGE_ACCOUNTS = "Accounts";
    public static final String PAGE_PARTNERS = "Partners";
    public static final String PAGE_IMPORT = "Partner Data Import";
    public static final String PAGE_REQUESTS = "Requests";
    public static final String PAGE_VOLUNTEERS = "Volunteers";
    public static final String PAGE_DELIVERIES = "Deliveries";
    public static final String PAGE_AVAILABILITY = "My Availability";
    public static final String PAGE_INVENTORY = "Inventory";
    public static final String PAGE_REPORTS = "Reports";
    public static final String PAGE_MAKE_DONATION = "Make Donation";
    public static final String PAGE_MY_DONATIONS = "My Donations";
    public static final String PAGE_DONATION_HISTORY = "Donation History";
    public static final String PAGE_VIEW_STOCK = "View Stock";
    public static final String PAGE_MANAGE_STOCK = "Manage Stock";
    public static final String PAGE_AID_KITS = "Aid Kits";
    public static final String PAGE_RESERVATIONS = "Reservations";

    private RoleDashboards() {
    }

    public static DashboardConfig forRole(Role role) {
        if (role == null) {
            throw new IllegalArgumentException("Role cannot be null");
        }
        return switch (role) {
            case COORDINATOR -> new DashboardConfig("Coordinator Dashboard", List.of(
                    PAGE_ACCOUNTS, PAGE_PARTNERS, PAGE_IMPORT, PAGE_REQUESTS, PAGE_VOLUNTEERS,
                    PAGE_INVENTORY, PAGE_DELIVERIES, PAGE_REPORTS));
            case DONOR -> new DashboardConfig("Donor Dashboard",
                    List.of(PAGE_MAKE_DONATION, PAGE_MY_DONATIONS, PAGE_DONATION_HISTORY));
            case WAREHOUSE_STAFF -> new DashboardConfig("Warehouse Dashboard",
                    List.of(PAGE_VIEW_STOCK, PAGE_MANAGE_STOCK, PAGE_AID_KITS, PAGE_RESERVATIONS));
            case VOLUNTEER -> new DashboardConfig("Volunteer Dashboard",
                    List.of(PAGE_AVAILABILITY, "My Deliveries"));
        };
    }
}
