package com.example.carelink;

import com.example.carelink.controller.LoginController;
import com.example.carelink.controller.PartnerImportController;
import com.example.carelink.controller.SignupController;
import com.example.carelink.dao.AccountDAO;
import com.example.carelink.dao.AllocationDAO;
import com.example.carelink.dao.AidKitDAO;
import com.example.carelink.dao.AssistanceRequestDAO;
import com.example.carelink.dao.AvailabilityDAO;
import com.example.carelink.dao.DeliveryDAO;
import com.example.carelink.dao.DispatchDAO;
import com.example.carelink.dao.DonationDAO;
import com.example.carelink.dao.MockFeedDAO;
import com.example.carelink.dao.PartnerDAO;
import com.example.carelink.dao.PartnerImportDAO;
import com.example.carelink.dao.PermissionDAO;
import com.example.carelink.dao.ReportDAO;
import com.example.carelink.dao.RequestKitDAO;
import com.example.carelink.dao.ShortageAlertDAO;
import com.example.carelink.dao.StockLotDAO;
import com.example.carelink.dao.SupplyItemDAO;
import com.example.carelink.dao.VolunteerDAO;
import com.example.carelink.service.AccountService;
import com.example.carelink.service.AidKitService;
import com.example.carelink.service.AllocationService;
import com.example.carelink.service.AllocationPlanner;
import com.example.carelink.service.AssistanceRequestService;
import com.example.carelink.service.AvailabilityService;
import com.example.carelink.service.DeliveryService;
import com.example.carelink.service.DispatchCommandExecutor;
import com.example.carelink.service.DispatchService;
import com.example.carelink.service.InventoryService;
import com.example.carelink.service.JdbcRequestIntakeGateway;
import com.example.carelink.service.PartnerImportService;
import com.example.carelink.service.PartnerInbox;
import com.example.carelink.service.PartnerService;
import com.example.carelink.service.PermissionService;
import com.example.carelink.service.ReportService;
import com.example.carelink.service.RequestIntakeGateway;
import com.example.carelink.service.VolunteerService;
import com.example.carelink.service.ReliefEventPublisher;
import com.example.carelink.service.RequestStatusView;
import com.example.carelink.service.ShortageAlertPanel;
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
    private final InventoryService inventoryService;
    private final AidKitService aidKitService;
    private final ReportService reportService;
    private final AssistanceRequestService requestService;
    private final AllocationPlanner allocationPlanner;
    private final AllocationService allocationService;
    private final DeliveryService deliveryService;
    private final DispatchDAO dispatchDAO;
    private final ReliefEventPublisher reliefEventPublisher;
    private final DispatchCommandExecutor dispatchCommandExecutor;
    private final DispatchService dispatchService;
    private final PartnerInbox partnerInbox;
    private final RequestStatusView requestStatusView;
    private final ShortageAlertPanel shortageAlertPanel;
    private final PageFactory pageFactory;
    private final ViewLoader viewLoader;

    public AppContext() {
        AccountDAO accountDAO = new AccountDAO();
        VolunteerDAO volunteerDAO = new VolunteerDAO();
        PermissionDAO permissionDAO = new PermissionDAO();
        AvailabilityDAO availabilityDAO = new AvailabilityDAO();
        PartnerDAO partnerDAO = new PartnerDAO();
        PartnerImportDAO partnerImportDAO = new PartnerImportDAO();
        SupplyItemDAO supplyItemDAO = new SupplyItemDAO();
        DonationDAO donationDAO = new DonationDAO();
        StockLotDAO stockLotDAO = new StockLotDAO();
        AidKitDAO aidKitDAO = new AidKitDAO();
        AssistanceRequestDAO assistanceRequestDAO = new AssistanceRequestDAO();
        RequestKitDAO requestKitDAO = new RequestKitDAO();
        AllocationDAO allocationDAO = new AllocationDAO();
        DeliveryDAO deliveryDAO = new DeliveryDAO();
        dispatchDAO = new DispatchDAO();
        ShortageAlertDAO shortageAlertDAO = new ShortageAlertDAO();
        ReportDAO reportDAO = new ReportDAO();
        RequestIntakeGateway intakeGateway = new JdbcRequestIntakeGateway();
        mockFeedDAO = new MockFeedDAO();

        reliefEventPublisher = new ReliefEventPublisher(dispatchDAO);
        partnerInbox = new PartnerInbox(dispatchDAO);
        requestStatusView = new RequestStatusView(dispatchDAO);
        shortageAlertPanel = new ShortageAlertPanel();
        reliefEventPublisher.subscribe(partnerInbox);
        reliefEventPublisher.subscribe(requestStatusView);
        reliefEventPublisher.subscribe(shortageAlertPanel);

        permissionService = new PermissionService(permissionDAO, accountDAO);
        accountService = new AccountService(accountDAO, volunteerDAO);
        partnerService = new PartnerService(partnerDAO);
        volunteerService = new VolunteerService(volunteerDAO, accountDAO);
        availabilityService = new AvailabilityService(availabilityDAO, volunteerDAO, permissionService);
        partnerImportService = new PartnerImportService(partnerDAO, partnerImportDAO, intakeGateway, permissionService);
        inventoryService = new InventoryService(supplyItemDAO, stockLotDAO, donationDAO, partnerDAO, accountDAO);
        aidKitService = new AidKitService(aidKitDAO, supplyItemDAO, inventoryService);
        reportService = new ReportService(reportDAO);
        requestService = new AssistanceRequestService(
                assistanceRequestDAO, partnerDAO, supplyItemDAO, requestKitDAO, aidKitService,
                permissionService, reliefEventPublisher);
        allocationPlanner = new AllocationPlanner(stockLotDAO);
        allocationService = new AllocationService(requestService, assistanceRequestDAO, allocationDAO,
                stockLotDAO, allocationPlanner, shortageAlertDAO, requestKitDAO, aidKitService,
                permissionService, reliefEventPublisher);
        deliveryService = new DeliveryService(deliveryDAO, allocationDAO, stockLotDAO, permissionService);
        dispatchCommandExecutor = new DispatchCommandExecutor();
        dispatchService = new DispatchService(deliveryService, availabilityService,
                dispatchDAO, reliefEventPublisher, permissionService);

        pageFactory = new PageFactory(accountService, permissionService, partnerService,
                volunteerService, availabilityService, inventoryService, aidKitService, reportService,
                requestService, allocationService, deliveryService, dispatchService,
                dispatchCommandExecutor, partnerInbox, requestStatusView, shortageAlertPanel);
        viewLoader = new ViewLoader(this::createController);
    }

    public AccountService accountService() { return accountService; }
    public PermissionService permissionService() { return permissionService; }
    public PartnerService partnerService() { return partnerService; }
    public VolunteerService volunteerService() { return volunteerService; }
    public AvailabilityService availabilityService() { return availabilityService; }
    public PartnerImportService partnerImportService() { return partnerImportService; }
    public InventoryService inventoryService() { return inventoryService; }
    public AidKitService aidKitService() { return aidKitService; }
    public ReportService reportService() { return reportService; }
    public AssistanceRequestService requestService() { return requestService; }
    public AllocationPlanner allocationPlanner() { return allocationPlanner; }
    public AllocationService allocationService() { return allocationService; }
    public DeliveryService deliveryService() { return deliveryService; }
    public DispatchService dispatchService() { return dispatchService; }
    public DispatchCommandExecutor dispatchCommandExecutor() { return dispatchCommandExecutor; }
    public ReliefEventPublisher reliefEventPublisher() { return reliefEventPublisher; }
    public PartnerInbox partnerInbox() { return partnerInbox; }
    public RequestStatusView requestStatusView() { return requestStatusView; }
    public ShortageAlertPanel shortageAlertPanel() { return shortageAlertPanel; }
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
            return new DashboardController(permissionService, inventoryService, aidKitService,
                    reportService, pageFactory, viewLoader);
        }
        throw new IllegalArgumentException("No controller is registered for " + type.getName());
    }
}
