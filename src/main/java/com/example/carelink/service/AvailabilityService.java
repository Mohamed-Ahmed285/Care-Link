package com.example.carelink.service;

import com.example.carelink.dao.AvailabilityDAO;
import com.example.carelink.dao.VolunteerDAO;
import com.example.carelink.model.Account;
import com.example.carelink.model.AvailabilitySlot;
import com.example.carelink.model.AvailabilityStatus;
import com.example.carelink.model.Permission;
import com.example.carelink.model.Role;
import com.example.carelink.model.Volunteer;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Optional;

public class AvailabilityService {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final AvailabilityDAO availabilityDAO;
    private final VolunteerDAO volunteerDAO;
    private final PermissionService permissionService;

    public AvailabilityService(AvailabilityDAO availabilityDAO, VolunteerDAO volunteerDAO,
                               PermissionService permissionService) {
        this.availabilityDAO = availabilityDAO;
        this.volunteerDAO = volunteerDAO;
        this.permissionService = permissionService;
    }

    private boolean ownsVolunteerProfile(Account account, int volunteerId) throws SQLException {
        if (account == null || account.getRole() != Role.VOLUNTEER) {
            return false;
        }
        Optional<Volunteer> volunteer = volunteerDAO.getVolunteerByAccountId(account.getAccountId());
        return volunteer.isPresent() && volunteer.get().getVolunteerId() == volunteerId;
    }

    private void checkPermission(Account account, int volunteerId) throws SQLException {
        if (!PermissionService.isCoordinator(account) && !ownsVolunteerProfile(account, volunteerId)) {
            throw new SecurityException("You are not allowed to access this availability.");
        }
    }

    public void addAvailability(Account currentAccount, AvailabilitySlot slot) throws SQLException {
        if (slot == null) {
            throw new IllegalArgumentException("Availability cannot be null.");
        }
        if (slot.getVolunteerId() <= 0) {
            throw new IllegalArgumentException("Invalid volunteer ID.");
        }
        checkPermission(currentAccount, slot.getVolunteerId());

        LocalDateTime start = parse(slot.getStartTime());
        LocalDateTime end = parse(slot.getEndTime());
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("End time must be after start time.");
        }
        if (slot.getStatus() == null) {
            throw new IllegalArgumentException("Availability status is required.");
        }
        if (slot.getStatus() == AvailabilityStatus.BOOKED) {
            throw new IllegalArgumentException("A new slot cannot start as booked.");
        }
        // Compare in the canonical text format so the SQL string comparison is correct.
        String startText = start.format(FORMATTER);
        String endText = end.format(FORMATTER);
        if (availabilityDAO.hasOverlap(slot.getVolunteerId(), startText, endText)) {
            throw new IllegalArgumentException("This slot overlaps another availability slot.");
        }
        AvailabilitySlot saved = new AvailabilitySlot(slot.getVolunteerId(), startText, endText, slot.getStatus());
        availabilityDAO.addAvailability(saved);
        slot.setAvailabilityId(saved.getAvailabilityId());
    }

    public List<AvailabilitySlot> getAvailabilityByVolunteer(Account currentAccount, int volunteerId)
            throws SQLException {
        if (volunteerId <= 0) {
            throw new IllegalArgumentException("Invalid volunteer ID.");
        }
        checkPermission(currentAccount, volunteerId);
        return availabilityDAO.getAvailabilityByVolunteer(volunteerId);
    }

    /** Switches a slot between AVAILABLE and UNAVAILABLE (booked slots cannot be changed here). */
    public void updateStatus(Account currentAccount, int availabilityId, AvailabilityStatus status)
            throws SQLException {
        AvailabilitySlot slot = load(availabilityId);
        checkPermission(currentAccount, slot.getVolunteerId());
        if (status == AvailabilityStatus.BOOKED) {
            throw new IllegalArgumentException("Slots are booked by dispatch, not edited directly.");
        }
        if (slot.getStatus() == AvailabilityStatus.BOOKED) {
            throw new IllegalArgumentException("This slot is booked for a pickup.");
        }
        availabilityDAO.updateStatus(availabilityId, status);
    }

    public void deleteAvailability(Account currentAccount, int availabilityId) throws SQLException {
        AvailabilitySlot slot = load(availabilityId);
        checkPermission(currentAccount, slot.getVolunteerId());
        if (slot.getStatus() == AvailabilityStatus.BOOKED) {
            throw new IllegalArgumentException("This slot is booked for a pickup and cannot be removed.");
        }
        availabilityDAO.delete(availabilityId);
    }

    // ---- hooks for dispatch (teammate 5) -------------------------------------------------

    /** Volunteers with an AVAILABLE slot covering the whole time window. */
    public List<Volunteer> findAvailableVolunteers(Account currentAccount, String from, String to)
            throws SQLException {
        permissionService.requirePermission(currentAccount, Permission.DISPATCH,
                "Only coordinators or staff with the dispatch role can look up available volunteers.");
        String[] window = canonical(from, to);
        return availabilityDAO.findAvailableVolunteers(window[0], window[1]);
    }

    /** The AVAILABLE slot of a volunteer that covers the window, if there is one. */
    public Optional<AvailabilitySlot> findCoveringSlot(Account currentAccount, int volunteerId,
                                                       String from, String to) throws SQLException {
        permissionService.requirePermission(currentAccount, Permission.DISPATCH,
                "Only coordinators or staff with the dispatch role can look up availability.");
        String[] window = canonical(from, to);
        return availabilityDAO.findCoveringSlot(volunteerId, window[0], window[1]);
    }

    /** Marks an AVAILABLE slot as BOOKED when a pickup is scheduled. */
    public void bookSlot(Account currentAccount, int availabilityId) throws SQLException {
        permissionService.requirePermission(currentAccount, Permission.DISPATCH,
                "Only coordinators or staff with the dispatch role can book volunteers.");
        AvailabilitySlot slot = load(availabilityId);
        if (slot.getStatus() != AvailabilityStatus.AVAILABLE) {
            throw new IllegalArgumentException("This slot is not available for booking.");
        }
        availabilityDAO.updateStatus(availabilityId, AvailabilityStatus.BOOKED);
    }

    /** Frees a BOOKED slot again, e.g. when a pickup is cancelled. */
    public void releaseSlot(Account currentAccount, int availabilityId) throws SQLException {
        permissionService.requirePermission(currentAccount, Permission.DISPATCH,
                "Only coordinators or staff with the dispatch role can release volunteers.");
        AvailabilitySlot slot = load(availabilityId);
        if (slot.getStatus() != AvailabilityStatus.BOOKED) {
            throw new IllegalArgumentException("This slot is not booked.");
        }
        availabilityDAO.updateStatus(availabilityId, AvailabilityStatus.AVAILABLE);
    }

    private AvailabilitySlot load(int availabilityId) throws SQLException {
        return availabilityDAO.getById(availabilityId)
                .orElseThrow(() -> new IllegalArgumentException("Availability slot does not exist."));
    }

    private String[] canonical(String from, String to) {
        LocalDateTime start = parse(from);
        LocalDateTime end = parse(to);
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("End time must be after start time.");
        }
        return new String[]{start.format(FORMATTER), end.format(FORMATTER)};
    }

    private LocalDateTime parse(String text) {
        try {
            return LocalDateTime.parse(text, FORMATTER);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new IllegalArgumentException("Invalid date format. Use yyyy-MM-dd HH:mm.");
        }
    }
}
