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

    private RoleDashboards() {
    }

    public static DashboardConfig forRole(Role role) {
        if (role == null) {
            throw new IllegalArgumentException("Role cannot be null");
        }
        return switch (role) {
            case COORDINATOR -> new DashboardConfig("Coordinator Dashboard", List.of(
                    PAGE_ACCOUNTS, PAGE_PARTNERS, PAGE_IMPORT, PAGE_REQUESTS, PAGE_VOLUNTEERS,
                    "Inventory", PAGE_DELIVERIES, "Reports"));
            case DONOR -> new DashboardConfig("Donor Dashboard",
                    List.of("Make Donation", "My Donations", "Donation History"));
            case WAREHOUSE_STAFF -> new DashboardConfig("Warehouse Dashboard",
                    List.of("View Stock", "Manage Stock", "Aid Kits", "Reservations"));
            case VOLUNTEER -> new DashboardConfig("Volunteer Dashboard",
                    List.of(PAGE_AVAILABILITY, "My Deliveries"));
        };
    }
}
