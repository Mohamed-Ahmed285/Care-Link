package com.example.carelink.service;

import com.example.carelink.dao.AssistanceRequestDAO;
import com.example.carelink.dao.PartnerDAO;
import com.example.carelink.dao.SupplyItemDAO;
import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Account;
import com.example.carelink.model.AssistanceRequest;
import com.example.carelink.model.PartnerOrganization;
import com.example.carelink.model.Permission;
import com.example.carelink.model.RequestLine;
import com.example.carelink.model.RequestType;
import com.example.carelink.model.SupplyItem;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

public class AssistanceRequestService {
    private final AssistanceRequestDAO requests;
    private final PartnerDAO partners;
    private final SupplyItemDAO items;
    private final PermissionService permissions;

    public AssistanceRequestService(AssistanceRequestDAO requests, PartnerDAO partners,
                                    SupplyItemDAO items, PermissionService permissions) {
        this.requests = requests;
        this.partners = partners;
        this.items = items;
        this.permissions = permissions;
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

    public int submit(Account account, String requester, String phone, String address,
                      Integer partnerId, RequestType type, int urgency, boolean refrigerated,
                      String details, List<RequestLine> lines) throws SQLException {
        requireIntake(account);
        if (requester.isBlank() || address.isBlank() || type == null || lines.isEmpty()) {
            throw new IllegalArgumentException("Enter a requester, address, request type and at least one item.");
        }
        if (urgency < 1 || urgency > 5 || (refrigerated && type != RequestType.FOOD)) {
            throw new IllegalArgumentException("Use urgency 1 to 5 and select refrigeration only for food.");
        }
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            if (partnerId != null && partners.getPartnerById(connection, partnerId)
                    .filter(PartnerOrganization::isActive).isEmpty()) {
                throw new IllegalArgumentException("Select an active partner.");
            }
            AssistanceRequest request = new AssistanceRequest(0, requester.trim(), phone.trim(), address.trim(),
                    partnerId, null, type, urgency, refrigerated, details.trim(), AssistanceRequest.Status.PENDING,
                    null, null, lines);
            int id = requests.insert(connection, request);
            for (RequestLine line : lines) {
                validateQuantity(line.quantity());
                requests.addLine(connection, id, line.itemId(), line.quantity());
            }
            connection.commit();
            return id;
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
            AssistanceRequest reviewed = requests.find(connection, id);
            connection.commit();
            return reviewed;
        }
    }

    public void reject(Account account, int id, String reason) throws SQLException {
        requireReview(account);
        if (reason.isBlank()) {
            throw new IllegalArgumentException("Enter a rejection reason.");
        }
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            requests.saveDecision(connection, id, account.getAccountId(), reason.trim());
        }
    }

    private AssistanceRequest reviewableRequest(Connection connection, int id) throws SQLException {
        AssistanceRequest request = requests.find(connection, id);
        if (!request.status().canReview()) {
            throw new IllegalStateException("This request is no longer open for review.");
        }
        return request;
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
