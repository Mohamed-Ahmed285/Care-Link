package com.example.carelink;

import com.example.carelink.controller.LoginController;
import com.example.carelink.controller.PartnerImportController;
import com.example.carelink.controller.SignupController;
import com.example.carelink.dao.AccountDAO;
import com.example.carelink.dao.AvailabilityDAO;
import com.example.carelink.dao.MockFeedDAO;
import com.example.carelink.dao.PartnerDAO;
import com.example.carelink.dao.PartnerImportDAO;
import com.example.carelink.dao.PermissionDAO;
import com.example.carelink.dao.VolunteerDAO;
import com.example.carelink.service.AccountService;
import com.example.carelink.service.AvailabilityService;
import com.example.carelink.service.JdbcRequestIntakeGateway;
import com.example.carelink.service.PartnerImportService;
import com.example.carelink.service.PartnerService;
import com.example.carelink.service.PermissionService;
import com.example.carelink.service.RequestIntakeGateway;
import com.example.carelink.service.VolunteerService;
import com.example.carelink.ui.PageFactory;
import com.example.carelink.ui.ViewLoader;

public final class AppContext {

    private final MockFeedDAO mockFeedDAO;
    private final PermissionService permissionService;
    private final AccountService accountService;
    private final PartnerService partnerService;
    private final VolunteerService volunteerService;
    private final AvailabilityService availabilityService;
    private final PartnerImportService partnerImportService;
    private final PageFactory pageFactory;
    private final ViewLoader viewLoader;

    public AppContext() {
        AccountDAO accountDAO = new AccountDAO();
        VolunteerDAO volunteerDAO = new VolunteerDAO();
        PermissionDAO permissionDAO = new PermissionDAO();
        AvailabilityDAO availabilityDAO = new AvailabilityDAO();
        PartnerDAO partnerDAO = new PartnerDAO();
        PartnerImportDAO partnerImportDAO = new PartnerImportDAO();
        RequestIntakeGateway intakeGateway = new JdbcRequestIntakeGateway();
        mockFeedDAO = new MockFeedDAO();

        permissionService = new PermissionService(permissionDAO, accountDAO);
        accountService = new AccountService(accountDAO, volunteerDAO);
        partnerService = new PartnerService(partnerDAO);
        volunteerService = new VolunteerService(volunteerDAO, accountDAO);
        availabilityService = new AvailabilityService(availabilityDAO, volunteerDAO, permissionService);
        partnerImportService = new PartnerImportService(partnerDAO, partnerImportDAO, intakeGateway, permissionService);

        pageFactory = new PageFactory(accountService, permissionService, partnerService,
                volunteerService, availabilityService);
        viewLoader = new ViewLoader(this::createController);
    }

    public AccountService accountService() { return accountService; }
    public PermissionService permissionService() { return permissionService; }
    public PartnerService partnerService() { return partnerService; }
    public VolunteerService volunteerService() { return volunteerService; }
    public AvailabilityService availabilityService() { return availabilityService; }
    public PartnerImportService partnerImportService() { return partnerImportService; }
    public MockFeedDAO mockFeedDAO() { return mockFeedDAO; }
    public ViewLoader viewLoader() { return viewLoader; }

    private Object createController(Class<?> type) {
        if (type == LoginController.class) {
            return new LoginController(accountService, viewLoader);
        }
        if (type == SignupController.class) {
            return new SignupController(accountService, viewLoader);
        }
        if (type == PartnerImportController.class) {
            return new PartnerImportController(partnerImportService, mockFeedDAO);
        }
        if (type == DashboardController.class) {
            return new DashboardController(permissionService, pageFactory, viewLoader);
        }
        throw new IllegalArgumentException("No controller is registered for " + type.getName());
    }
}
