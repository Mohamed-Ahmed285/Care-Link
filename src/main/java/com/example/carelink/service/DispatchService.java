package com.example.carelink.service;

import com.example.carelink.dao.DispatchDAO;
import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Account;
import com.example.carelink.model.AvailabilitySlot;
import com.example.carelink.model.Delivery;
import com.example.carelink.model.DispatchLogRow;
import com.example.carelink.model.Notification;
import com.example.carelink.model.Permission;
import com.example.carelink.model.VolunteerAssignment;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DispatchService {

    private static final Pattern SLOT_TAG_PATTERN = Pattern.compile("\\[slot#(\\d+)]");

    private final DeliveryService deliveryService;
    private final AvailabilityService availabilityService;
    private final DispatchDAO dispatchDAO;
    private final ReliefEventPublisher eventPublisher;
    private final PermissionService permissionService;

    public DispatchService(DeliveryService deliveryService, AvailabilityService availabilityService,
                           DispatchDAO dispatchDAO, ReliefEventPublisher eventPublisher) {
        this(deliveryService, availabilityService, dispatchDAO, eventPublisher, null);
    }

    public DispatchService(DeliveryService deliveryService, AvailabilityService availabilityService,
                           DispatchDAO dispatchDAO, ReliefEventPublisher eventPublisher,
                           PermissionService permissionService) {
        this.deliveryService = deliveryService;
        this.availabilityService = availabilityService;
        this.dispatchDAO = dispatchDAO;
        this.eventPublisher = eventPublisher;
        this.permissionService = permissionService;
    }

    public Delivery schedule(Account account, int allocationId) throws SQLException {
        Delivery delivery = deliveryService.schedule(account, allocationId);
        audit(account, delivery.getDeliveryId(), "SCHEDULE_PICKUP", "SUCCESS",
                "Pickup scheduled");
        eventPublisher.publish("DISPATCH_SCHEDULED", "DELIVERY",
                delivery.getDeliveryId(), "Pickup scheduled");
        return delivery;
    }

    public Delivery schedule(Account account, int allocationId, int volunteerId,
                             String from, String to) throws SQLException {
        if (volunteerId <= 0) {
            throw new IllegalArgumentException("Volunteer id must be positive.");
        }
        if (from == null || from.isBlank() || to == null || to.isBlank()) {
            throw new IllegalArgumentException("Pickup start and end times are required.");
        }
        AvailabilitySlot slot = availabilityService.findCoveringSlot(account, volunteerId, from, to)
                .orElseThrow(() -> new IllegalStateException(
                        "Selected volunteer does not have an AVAILABLE slot covering " + from + " to " + to + "."));

        Delivery delivery = deliveryService.schedule(account, allocationId);
        availabilityService.bookSlot(account, slot.getAvailabilityId());

        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            try {
                dispatchDAO.insertAssignment(connection, delivery.getDeliveryId(), volunteerId,
                        "Scheduled pickup (" + from + " to " + to + ") [slot#" + slot.getAvailabilityId() + "]");
                dispatchDAO.insertHistory(connection, delivery.getDeliveryId(), "SCHEDULE_PICKUP",
                        account == null ? null : account.getAccountId(), "SUCCESS",
                        "Volunteer #" + volunteerId + " assigned (" + from + " to " + to + ")");
                connection.commit();
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
        eventPublisher.publish("DISPATCH_SCHEDULED", "DELIVERY",
                delivery.getDeliveryId(), "Pickup scheduled for Volunteer #" + volunteerId);
        return delivery;
    }

    public Delivery pickUp(Account account, int deliveryId) throws SQLException {
        Delivery delivery = deliveryService.pickUp(account, deliveryId);
        eventPublisher.publish("DELIVERY_PICKED_UP", "DELIVERY",
                deliveryId, "Delivery picked up");
        return delivery;
    }

    public Delivery fail(Account account, int deliveryId, String reason) throws SQLException {
        Delivery delivery = deliveryService.fail(account, deliveryId, reason);
        String detail = delivery.getFailureReason() == null ? "Delivery failed"
                : "Delivery failed: " + delivery.getFailureReason();
        eventPublisher.publish("DELIVERY_FAILED", "DELIVERY", deliveryId, detail);
        return delivery;
    }

    public Delivery confirmHandoff(Account account, int deliveryId) throws SQLException {
        Delivery delivery = deliveryService.handOff(account, deliveryId);
        dispatchDAO.updateAssignmentStatus(deliveryId, "COMPLETED");
        audit(account, deliveryId, "CONFIRM_HANDOFF", "SUCCESS", "Handoff confirmed");
        eventPublisher.publish("HANDOFF_CONFIRMED", "DELIVERY",
                deliveryId, "Handoff confirmed");
        return delivery;
    }

    public Delivery cancel(Account account, int deliveryId, String reason) throws SQLException {
        Delivery delivery = deliveryService.cancel(account, deliveryId, reason);
        List<VolunteerAssignment> assignments = dispatchDAO.listAssignments(deliveryId);
        dispatchDAO.updateAssignmentStatus(deliveryId, "CANCELLED");
        releaseBookedSlots(account, assignments);
        String details = reason == null || reason.isBlank() ? "Dispatch cancelled" : reason.trim();
        audit(account, deliveryId, "CANCEL_DISPATCH", "SUCCESS", details);
        eventPublisher.publish("DISPATCH_CANCELLED", "DELIVERY", deliveryId, details);
        return delivery;
    }

    private void releaseBookedSlots(Account account, List<VolunteerAssignment> assignments) throws SQLException {
        for (VolunteerAssignment assignment : assignments) {
            if (!"ASSIGNED".equals(assignment.status()) || assignment.notes() == null) {
                continue;
            }
            Matcher matcher = SLOT_TAG_PATTERN.matcher(assignment.notes());
            if (matcher.find()) {
                int slotId = Integer.parseInt(matcher.group(1));
                try {
                    availabilityService.releaseSlot(account, slotId);
                } catch (IllegalArgumentException ignored) {
                    // Slot was already released or removed; keep cancellation resilient.
                }
            }
        }
    }

    public Delivery cancel(Account account, int deliveryId) throws SQLException {
        return cancel(account, deliveryId, null);
    }

    public Delivery retry(Account account, int deliveryId) throws SQLException {
        Delivery delivery = deliveryService.retry(account, deliveryId);
        audit(account, deliveryId, "RETRY_DISPATCH", "SUCCESS", "Dispatch retried");
        eventPublisher.publish("DISPATCH_RETRIED", "DELIVERY",
                deliveryId, "Dispatch retried");
        return delivery;
    }

    public List<VolunteerAssignment> listAssignments(Account account, int deliveryId) throws SQLException {
        deliveryService.getById(account, deliveryId);
        return dispatchDAO.listAssignments(deliveryId);
    }

    public Map<Integer, String> getAssignedVolunteerNames(Account account) throws SQLException {
        requireDispatch(account, "Dispatch permission is required to view assigned volunteers.");
        return dispatchDAO.getAssignedVolunteerNamesByDelivery();
    }

    public Map<Integer, String> getAllocationStatusesByDelivery(Account account) throws SQLException {
        requireDispatch(account, "Dispatch permission is required to view delivery allocation statuses.");
        return dispatchDAO.getAllocationStatusesByDelivery();
    }

    public Optional<DispatchDAO.TimeWindow> findNextAvailableSlotWindow(Account account) throws SQLException {
        requireDispatch(account, "Dispatch permission is required to look up volunteer availability.");
        return dispatchDAO.findNextAvailableSlotWindow();
    }

    public List<DispatchLogRow> getDispatchHistory(Account account) throws SQLException {
        requireDispatch(account, "Dispatch permission is required to view dispatch history.");
        return dispatchDAO.listHistory();
    }

    public List<Notification> getPartnerInbox(Account account, int partnerId) throws SQLException {
        requireDispatch(account, "Dispatch permission is required to view the partner inbox.");
        return dispatchDAO.listPartnerNotifications(partnerId);
    }

    public List<DispatchDAO.OpenShortageRow> listOpenShortageDetails(Account account) throws SQLException {
        requireDispatch(account, "Dispatch permission is required to view shortage alerts.");
        return dispatchDAO.listOpenShortageDetails();
    }

    private void requireDispatch(Account account, String message) throws SQLException {
        if (permissionService != null) {
            permissionService.requirePermission(account, Permission.DISPATCH, message);
        } else {
            PermissionService.requireCoordinator(account, message);
        }
    }

    private void audit(Account account, int deliveryId, String commandName,
                       String result, String details) throws SQLException {
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            dispatchDAO.insertHistory(connection, deliveryId, commandName,
                    account == null ? null : account.getAccountId(), result, details);
        }
    }
}
