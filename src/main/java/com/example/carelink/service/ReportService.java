package com.example.carelink.service;

import com.example.carelink.dao.ReportDAO;
import com.example.carelink.model.Account;
import com.example.carelink.model.DeliveryOutcomeSummary;
import com.example.carelink.model.InventoryReportRow;
import com.example.carelink.model.PendingNeedRow;
import com.example.carelink.model.Role;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;

/**
 * Plain reporting service reading committed SQLite records for inventory, pending needs, and delivery outcomes.
 */
public class ReportService {

    private static final int EXPIRING_SOON_DAYS = 14;

    private final ReportDAO reportDAO;

    public ReportService(ReportDAO reportDAO) {
        this.reportDAO = reportDAO;
    }

    public List<InventoryReportRow> getInventoryReport(Account account) throws SQLException {
        if (account == null || !account.isActive()
                || (account.getRole() != Role.COORDINATOR && account.getRole() != Role.WAREHOUSE_STAFF)) {
            throw new SecurityException("Only coordinators or warehouse staff can view the inventory report.");
        }
        LocalDate today = LocalDate.now();
        return reportDAO.getInventoryReport(today.toString(), today.plusDays(EXPIRING_SOON_DAYS).toString());
    }

    public List<PendingNeedRow> getPendingNeedsReport(Account coordinator) throws SQLException {
        PermissionService.requireCoordinator(coordinator, "Only coordinators can view the pending needs report.");
        return reportDAO.getPendingNeedsReport();
    }

    public DeliveryOutcomeSummary getDeliveryOutcomesReport(Account coordinator) throws SQLException {
        PermissionService.requireCoordinator(coordinator, "Only coordinators can view the delivery outcomes report.");
        return reportDAO.getDeliveryOutcomesSummary();
    }
}
