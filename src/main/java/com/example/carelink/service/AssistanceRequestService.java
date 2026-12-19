package com.example.carelink.service;

import com.example.carelink.dao.AssistanceRequestDAO;
import com.example.carelink.dao.PartnerDAO;
import com.example.carelink.dao.RequestKitDAO;
import com.example.carelink.dao.SupplyItemDAO;
import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Account;
import com.example.carelink.model.AidKit;
import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.PartnerOrganization;
import com.example.carelink.model.Permission;
import com.example.carelink.model.RequestKitLine;
import com.example.carelink.model.RequestLine;
import com.example.carelink.model.RequestType;
import com.example.carelink.model.SupplyItem;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class AssistanceRequestService {
    private final AssistanceRequestDAO requests;
    private final PartnerDAO partners;
    private final SupplyItemDAO items;
    private final RequestKitDAO requestKitDAO;
    private final AidKitService aidKitService;
    private final PermissionService permissions;
    private final ReliefEventPublisher reliefEventPublisher;

    public AssistanceRequestService(AssistanceRequestDAO requests, PartnerDAO partners,
                                    SupplyItemDAO items, RequestKitDAO requestKitDAO,
                                    AidKitService aidKitService, PermissionService permissions) {
        this(requests, partners, items, requestKitDAO, aidKitService, permissions, null);
    }

    public AssistanceRequestService(AssistanceRequestDAO requests, PartnerDAO partners,
                                    SupplyItemDAO items, RequestKitDAO requestKitDAO,
                                    AidKitService aidKitService, PermissionService permissions,
                                    ReliefEventPublisher reliefEventPublisher) {
        this.requests = requests;
        this.partners = partners;
        this.items = items;
        this.requestKitDAO = requestKitDAO;
        this.aidKitService = aidKitService;
        this.permissions = permissions;
        this.reliefEventPublisher = reliefEventPublisher;
    }

    public List<AssistanceRequest> getRequests(Account account) throws SQLException {
        requireReview(account);
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            return requests.list(connection, false);
        }
    }

    public List<AssistanceRequest> getApprovedRequests(Account account) throws SQLException {
        requireReview(account);
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            return requests.list(connection, true);
        }
    }

    public List<PartnerOrganization> getIntakePartners(Account account) throws SQLException {
        requireIntake(account);
        return partners.getAllPartners().stream().filter(PartnerOrganization::isActive).toList();
    }

    public List<SupplyItem> getCatalog(Account account) throws SQLException {
        if (!permissions.hasPermission(account, Permission.INTAKE)) {
            requireReview(account);
        }
        return items.getActiveItems();
    }

    public List<AidKit> getAvailableKits(Account account) throws SQLException {
        if (!permissions.hasPermission(account, Permission.INTAKE)) {
            requireReview(account);
        }
        return aidKitService.getActiveKits().stream()
                .filter(kit -> !kit.expand(1).isEmpty())
                .toList();
    }

    public Map<Integer, List<RequestKitLine>> getRequestKits(Account account) throws SQLException {
        requireReview(account);
        return requestKitDAO.findAllGroupedByRequest();
    }

    public int submit(Account account, String requester, String phone, String address,
                      Integer partnerId, RequestType type, int urgency, boolean refrigerated,
                      String details, List<RequestLine> lines) throws SQLException {
        return submit(account, requester, phone, address, partnerId, type, urgency,
                refrigerated, details, lines, Map.of());
    }

    public int submit(Account account, String requester, String phone, String address,
                      Integer partnerId, RequestType type, int urgency, boolean refrigerated,
                      String details, List<RequestLine> lines, Map<Integer, Integer> kitQuantities)
            throws SQLException {
        requireIntake(account);
        List<RequestLine> safeLines = lines == null ? List.of() : lines;
        Map<Integer, Integer> safeKits = kitQuantities == null ? Map.of() : kitQuantities;
        if (requester.isBlank() || address.isBlank() || type == null
                || (safeLines.isEmpty() && safeKits.isEmpty())) {
            throw new IllegalArgumentException(
                    "Enter a requester, address, request type and at least one item or aid kit.");
        }
        if (urgency < 1 || urgency > 5 || (refrigerated && type != RequestType.FOOD)) {
            throw new IllegalArgumentException("Use urgency 1 to 5 and select refrigeration only for food.");
        }
        Map<Integer, Integer> expandedTotals = expandValidatedKits(safeKits);

        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            try {
                if (partnerId != null && partners.getPartnerById(connection, partnerId)
                        .filter(PartnerOrganization::isActive).isEmpty()) {
                    throw new IllegalArgumentException("Select an active partner.");
                }
                AssistanceRequest request = new AssistanceRequest(0, requester.trim(), phone.trim(), address.trim(),
                        partnerId, null, type, urgency, refrigerated, details.trim(), AssistanceRequest.Status.PENDING,
                        null, null, safeLines);
                int id = requests.insert(connection, request);
                for (RequestLine line : safeLines) {
                    validateQuantity(line.quantity());
                    requests.addLine(connection, id, line.itemId(), line.quantity());
                }
                for (Map.Entry<Integer, Integer> kitEntry : safeKits.entrySet()) {
                    requestKitDAO.upsertKit(connection, id, kitEntry.getKey(), kitEntry.getValue());
                }
                if (!expandedTotals.isEmpty()) {
                    requestKitDAO.syncExpandedItems(connection, id, expandedTotals);
                }
                connection.commit();
                return id;
            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            }
        }
    }

    public void addKit(Account account, int requestId, int kitId, int kitCount) throws SQLException {
        requireReview(account);
        validateQuantity(kitCount);

        Map<Integer, Integer> combinedKits = new LinkedHashMap<>();
        for (RequestKitLine existing : requestKitDAO.findByRequestId(requestId)) {
            combinedKits.merge(existing.kitId(), existing.quantity(), Integer::sum);
        }
        combinedKits.merge(kitId, kitCount, Integer::sum);
        Map<Integer, Integer> expandedTotals = expandValidatedKits(combinedKits);

        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            try {
                reviewableRequest(connection, requestId);
                requestKitDAO.upsertKit(connection, requestId, kitId, kitCount);
                requestKitDAO.syncExpandedItems(connection, requestId, expandedTotals);
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                throw e;
            }
        }
    }

    public void addItem(Account account, int id, int itemId, int quantity) throws SQLException {
        requireReview(account);
        validateQuantity(quantity);
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            AssistanceRequest request = reviewableRequest(connection, id);
            if (request.lines().stream().anyMatch(line -> line.itemId() == itemId)) {
                throw new IllegalArgumentException("That item is already on the request.");
            }
            requests.addLine(connection, id, itemId, quantity);
            connection.commit();
        }
    }

    public AssistanceRequest verifyAndReview(Account account, int id) throws SQLException {
        requireReview(account);
        AssistanceRequest reviewed;
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            AssistanceRequest request = reviewableRequest(connection, id);
            PartnerOrganization partner = request.partnerId() == null ? null
                    : partners.getPartnerById(connection, request.partnerId()).orElse(null);
            // Save the checks and the review decision in the same transaction.
            String reason = null;
            for (VerificationHandler.Result result : VerificationHandler.forRequest(request).verify(request, partner)) {
                requests.recordCheck(connection, id, account.getAccountId(), result.checkName(), result.reason());
                if (!result.passed()) {
                    reason = result.reason();
                }
            }
            requests.saveDecision(connection, id, account.getAccountId(), reason);
            reviewed = requests.find(connection, id);
            connection.commit();
        }
        if (reliefEventPublisher != null) {
            if (reviewed.status() == AssistanceRequest.Status.APPROVED) {
                reliefEventPublisher.publish("REQUEST_APPROVED", "REQUEST", id,
                        "Approved for " + reviewed.requester());
            } else {
                reliefEventPublisher.publish("REQUEST_REJECTED", "REQUEST", id,
                        "Rejected: " + (reviewed.rejectionReason() == null ? "Failed verification" : reviewed.rejectionReason()));
            }
        }
        return reviewed;
    }

    public void reject(Account account, int id, String reason) throws SQLException {
        requireReview(account);
        if (reason.isBlank()) {
            throw new IllegalArgumentException("Enter a rejection reason.");
        }
        String trimmed = reason.trim();
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            requests.saveDecision(connection, id, account.getAccountId(), trimmed);
        }
        if (reliefEventPublisher != null) {
            reliefEventPublisher.publish("REQUEST_REJECTED", "REQUEST", id, "Rejected: " + trimmed);
        }
    }

    private AssistanceRequest reviewableRequest(Connection connection, int id) throws SQLException {
        AssistanceRequest request = requests.find(connection, id);
        if (!request.status().canReview()) {
            throw new IllegalStateException("This request is no longer open for review.");
        }
        return request;
    }

    private Map<Integer, Integer> expandValidatedKits(Map<Integer, Integer> kitQuantities) throws SQLException {
        Map<Integer, Integer> expandedTotals = new LinkedHashMap<>();
        for (Map.Entry<Integer, Integer> entry : kitQuantities.entrySet()) {
            int kitId = entry.getKey();
            int kitCount = entry.getValue();
            validateQuantity(kitCount);
            AidKit kit = aidKitService.loadKitTree(kitId);
            if (!kit.isActive()) {
                throw new IllegalArgumentException("Aid kit '" + kit.getKitName() + "' is inactive.");
            }
            Map<Integer, Integer> kitItems = aidKitService.expandKitToItemIds(kitId, kitCount);
            if (kitItems.isEmpty()) {
                throw new IllegalArgumentException("Aid kit '" + kit.getKitName() + "' has no supply items.");
            }
            for (Map.Entry<Integer, Integer> itemEntry : kitItems.entrySet()) {
                expandedTotals.merge(itemEntry.getKey(), itemEntry.getValue(), Integer::sum);
            }
        }
        return expandedTotals;
    }

    private void validateQuantity(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Enter a positive whole-number quantity.");
        }
    }

    private void requireReview(Account account) throws SQLException {
        permissions.requirePermission(account, Permission.REVIEW, "Review permission is required.");
    }

    private void requireIntake(Account account) throws SQLException {
        permissions.requirePermission(account, Permission.INTAKE, "Intake permission is required.");
    }
}
