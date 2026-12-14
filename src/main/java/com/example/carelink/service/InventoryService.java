package com.example.carelink.service;

import com.example.carelink.dao.AccountDAO;
import com.example.carelink.dao.DonationDAO;
import com.example.carelink.dao.PartnerDAO;
import com.example.carelink.dao.StockLotDAO;
import com.example.carelink.dao.SupplyItemDAO;
import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Account;
import com.example.carelink.model.DonationDelivery;
import com.example.carelink.model.DonationItemLine;
import com.example.carelink.model.DonationStatus;
import com.example.carelink.model.LotStatus;
import com.example.carelink.model.PartnerOrganization;
import com.example.carelink.model.Role;
import com.example.carelink.model.StockLot;
import com.example.carelink.model.SupplyItem;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class InventoryService {

    private static final Pattern PLEDGE_ENVELOPE_PATTERN = Pattern.compile(
            "^Pledge:\\s+(.+?)(?:\\s+-\\s+.*)?$");
    private static final Pattern PLEDGE_ITEM_PATTERN = Pattern.compile(
            "^(\\d+)\\s+\\S+\\s+of\\s+(.+?)(?:\\s+\\(exp\\s+(\\d{4}-\\d{2}-\\d{2})\\))?$");

    private final SupplyItemDAO supplyItemDAO;
    private final StockLotDAO stockLotDAO;
    private final DonationDAO donationDAO;
    private final PartnerDAO partnerDAO;
    private final AccountDAO accountDAO;

    public InventoryService(SupplyItemDAO supplyItemDAO, StockLotDAO stockLotDAO,
                            DonationDAO donationDAO, PartnerDAO partnerDAO, AccountDAO accountDAO) {
        this.supplyItemDAO = supplyItemDAO;
        this.stockLotDAO = stockLotDAO;
        this.donationDAO = donationDAO;
        this.partnerDAO = partnerDAO;
        this.accountDAO = accountDAO;
    }

    static void requireInventoryManager(Account account) {
        if (account == null || !account.isActive()
                || (account.getRole() != Role.COORDINATOR && account.getRole() != Role.WAREHOUSE_STAFF)) {
            throw new SecurityException("Only coordinators or warehouse staff can manage inventory.");
        }
    }

    private static void requireLoggedIn(Account account) {
        if (account == null || !account.isActive()) {
            throw new SecurityException("An active account is required.");
        }
    }

    // ---- Supply Items Catalog --------------------------------------------------------------

    public SupplyItem createItem(Account staff, SupplyItem item) throws SQLException {
        requireInventoryManager(staff);
        validateItem(item);
        String name = item.getItemName().trim();
        if (supplyItemDAO.getByName(name).isPresent()) {
            throw new IllegalArgumentException("A supply item with this name already exists.");
        }
        SupplyItem normalized = new SupplyItem(
                name,
                item.getCategory().trim().toUpperCase(Locale.ROOT),
                item.getUnit().trim().toUpperCase(Locale.ROOT),
                blankToNull(item.getDescription()),
                item.requiresExpiry()
        );
        normalized.setActive(item.isActive());
        supplyItemDAO.addItem(normalized);
        item.setItemId(normalized.getItemId());
        return normalized;
    }

    public void updateItem(Account staff, SupplyItem item) throws SQLException {
        requireInventoryManager(staff);
        validateItem(item);
        if (item.getItemId() <= 0 || supplyItemDAO.getById(item.getItemId()).isEmpty()) {
            throw new IllegalArgumentException("Supply item does not exist.");
        }
        String name = item.getItemName().trim();
        Optional<SupplyItem> duplicate = supplyItemDAO.getByName(name);
        if (duplicate.isPresent() && duplicate.get().getItemId() != item.getItemId()) {
            throw new IllegalArgumentException("A supply item with this name already exists.");
        }
        SupplyItem updated = new SupplyItem(
                item.getItemId(),
                name,
                item.getCategory().trim().toUpperCase(Locale.ROOT),
                item.getUnit().trim().toUpperCase(Locale.ROOT),
                blankToNull(item.getDescription()),
                item.isActive(),
                item.requiresExpiry()
        );
        supplyItemDAO.updateItem(updated);
    }

    public void deleteItem(Account staff, int itemId) throws SQLException {
        requireInventoryManager(staff);
        supplyItemDAO.getById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Supply item does not exist."));
        List<String> refs = supplyItemDAO.getReferencingAreas(itemId);
        if (!refs.isEmpty()) {
            throw new IllegalArgumentException("Cannot delete this item because it is used by: "
                    + String.join(", ", refs) + ". Uncheck Active to deactivate it instead.");
        }
        supplyItemDAO.deleteItem(itemId);
    }

    public List<SupplyItem> getAllItems(Account account) throws SQLException {
        requireInventoryManager(account);
        return supplyItemDAO.getAllItems();
    }

    public List<SupplyItem> getActiveItems(Account account) throws SQLException {
        requireLoggedIn(account);
        return supplyItemDAO.getActiveItems();
    }

    // ---- Source lookups for Warehouse Staff & Coordinators ---------------------------------

    public List<Account> getDonorAccounts(Account staff) throws SQLException {
        requireInventoryManager(staff);
        return accountDAO.getAllAccounts().stream()
                .filter(a -> a.isActive() && a.getRole() == Role.DONOR)
                .toList();
    }

    public List<PartnerOrganization> getActivePartners(Account staff) throws SQLException {
        requireInventoryManager(staff);
        return partnerDAO.getAllPartners().stream()
                .filter(PartnerOrganization::isActive)
                .toList();
    }

    // ---- Donor Pledge Workflow -------------------------------------------------------------

    public DonationDelivery createDonorPledge(Account donor, int itemId, int quantity,
                                              String expiryDate, String notes) throws SQLException {
        return createDonorPledge(donor, List.of(new DonationItemLine(itemId, quantity, expiryDate)), notes);
    }

    public DonationDelivery createDonorPledge(Account donor, List<DonationItemLine> lines,
                                              String notes) throws SQLException {
        requireLoggedIn(donor);
        if (donor.getRole() != Role.DONOR) {
            throw new SecurityException("Only donor accounts can submit donor pledges.");
        }
        List<ValidatedLine> validated = validateLines(lines, true);

        StringBuilder summary = new StringBuilder("Pledge: ");
        for (int i = 0; i < validated.size(); i++) {
            ValidatedLine line = validated.get(i);
            if (i > 0) {
                summary.append("; ");
            }
            summary.append(line.quantity()).append(" ").append(line.item().getUnit())
                    .append(" of ").append(line.item().getItemName());
            if (line.expiryDate() != null) {
                summary.append(" (exp ").append(line.expiryDate()).append(")");
            }
        }
        if (notes != null && !notes.isBlank()) {
            summary.append(" - ").append(notes.trim());
        }

        DonationDelivery delivery = new DonationDelivery(
                donor.getAccountId(), null, null, summary.toString(), DonationStatus.EXPECTED);
        donationDAO.addDonation(delivery);
        return donationDAO.getById(delivery.getDonationId()).orElse(delivery);
    }

    public void cancelDonorPledge(Account account, int donationId) throws SQLException {
        requireLoggedIn(account);
        DonationDelivery donation = donationDAO.getById(donationId)
                .orElseThrow(() -> new IllegalArgumentException("Donation does not exist."));
        boolean ownerDonor = account.getRole() == Role.DONOR
                && donation.getDonorAccountId() != null
                && donation.getDonorAccountId() == account.getAccountId();
        boolean manager = account.getRole() == Role.COORDINATOR || account.getRole() == Role.WAREHOUSE_STAFF;
        if (!ownerDonor && !manager) {
            throw new SecurityException("You are not allowed to cancel this donation.");
        }
        if (donation.getStatus() != DonationStatus.EXPECTED) {
            throw new IllegalArgumentException("Only expected donations can be cancelled.");
        }
        donationDAO.updateStatus(donationId, DonationStatus.CANCELLED, null);
    }

    public List<DonationDelivery> getDonationsForDonor(Account donor) throws SQLException {
        requireLoggedIn(donor);
        if (donor.getRole() != Role.DONOR) {
            throw new SecurityException("Only donor accounts can view personal donations.");
        }
        return donationDAO.getByDonorAccount(donor.getAccountId());
    }

    // ---- Warehouse Receipt & Lot Management ------------------------------------------------

    /**
     * Records a received donation delivery and its initial StockLot in a single transaction.
     */
    public StockLot recordDonationWithLot(Account staff, Integer donorAccountId, Integer partnerId,
                                          int itemId, int quantity, String expiryDate, String notes)
            throws SQLException {
        List<StockLot> lots = recordDonationWithLots(staff, donorAccountId, partnerId,
                List.of(new DonationItemLine(itemId, quantity, expiryDate)), notes);
        return lots.get(0);
    }

    /**
     * Records a received donation delivery containing one or more StockLots atomically in a single transaction.
     */
    public List<StockLot> recordDonationWithLots(Account staff, Integer donorAccountId, Integer partnerId,
                                                 List<DonationItemLine> lines, String notes)
            throws SQLException {
        requireInventoryManager(staff);
        if ((donorAccountId == null && partnerId == null) || (donorAccountId != null && partnerId != null)) {
            throw new IllegalArgumentException("Choose either a donor account or a partner organization.");
        }
        if (donorAccountId != null) {
            Account donor = accountDAO.getAccountById(donorAccountId)
                    .orElseThrow(() -> new IllegalArgumentException("Donor account does not exist."));
            if (donor.getRole() != Role.DONOR) {
                throw new IllegalArgumentException("Selected account is not a donor account.");
            }
            if (!donor.isActive()) {
                throw new IllegalArgumentException("Selected donor account is inactive.");
            }
        } else {
            PartnerOrganization partner = partnerDAO.getPartnerById(partnerId)
                    .orElseThrow(() -> new IllegalArgumentException("Partner organization does not exist."));
            if (!partner.isActive()) {
                throw new IllegalArgumentException("Selected partner organization is inactive.");
            }
        }

        List<ValidatedLine> validated = validateLines(lines, false);
        DonationDelivery delivery = new DonationDelivery(
                donorAccountId, partnerId, staff.getAccountId(), blankToNull(notes), DonationStatus.RECEIVED);

        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            try {
                donationDAO.addDonation(connection, delivery);
                for (ValidatedLine line : validated) {
                    LotStatus initialStatus = isExpiredDate(line.expiryDate())
                            ? LotStatus.EXPIRED : LotStatus.AVAILABLE;
                    StockLot lot = new StockLot(line.item().getItemId(), delivery.getDonationId(),
                            line.quantity(), line.quantity(), line.expiryDate(), initialStatus);
                    stockLotDAO.addLot(connection, lot);
                }
                connection.commit();
                return stockLotDAO.getLotsByDonation(delivery.getDonationId());
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection, e);
                throw e;
            }
        }
    }

    /**
     * Marks an EXPECTED donor pledge as RECEIVED using all items, quantities, and expiry dates
     * stored in the pledge details, creating all corresponding StockLots atomically.
     */
    public List<StockLot> receiveExpectedDonationLots(Account staff, int donationId) throws SQLException {
        requireInventoryManager(staff);
        DonationDelivery donation = donationDAO.getById(donationId)
                .orElseThrow(() -> new IllegalArgumentException("Donation does not exist."));
        if (donation.getStatus() != DonationStatus.EXPECTED) {
            throw new IllegalArgumentException("Only EXPECTED donations can be marked as received.");
        }
        String notes = donation.getNotes();
        Matcher envelope = notes == null ? null : PLEDGE_ENVELOPE_PATTERN.matcher(notes.trim());
        if (envelope == null || !envelope.matches()) {
            throw new IllegalArgumentException(
                    "Pledge details could not be parsed. Please record this delivery manually.");
        }
        String[] segments = envelope.group(1).split("\\s*;\\s*");
        List<DonationItemLine> lines = new ArrayList<>();
        for (String segment : segments) {
            Matcher itemMatcher = PLEDGE_ITEM_PATTERN.matcher(segment.trim());
            if (!itemMatcher.matches()) {
                throw new IllegalArgumentException(
                        "Pledge details could not be parsed. Please record this delivery manually.");
            }
            int quantity = Integer.parseInt(itemMatcher.group(1));
            String itemName = itemMatcher.group(2).trim();
            String expiryDate = itemMatcher.group(3);
            SupplyItem item = supplyItemDAO.getByName(itemName)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Pledged supply item '" + itemName + "' was not found in the catalog."));
            lines.add(new DonationItemLine(item.getItemId(), quantity, expiryDate));
        }
        return receiveExpectedDonationLots(staff, donationId, lines);
    }

    public List<StockLot> receiveExpectedDonationLots(Account staff, int donationId,
                                                      List<DonationItemLine> lines) throws SQLException {
        requireInventoryManager(staff);
        DonationDelivery donation = donationDAO.getById(donationId)
                .orElseThrow(() -> new IllegalArgumentException("Donation does not exist."));
        if (donation.getStatus() != DonationStatus.EXPECTED) {
            throw new IllegalArgumentException("Only EXPECTED donations can be marked as received.");
        }
        List<ValidatedLine> validated = validateLines(lines, false);

        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            try {
                if (!donationDAO.markReceivedIfExpected(connection, donationId, staff.getAccountId())) {
                    throw new IllegalArgumentException("Only EXPECTED donations can be marked as received.");
                }
                for (ValidatedLine line : validated) {
                    LotStatus initialStatus = isExpiredDate(line.expiryDate())
                            ? LotStatus.EXPIRED : LotStatus.AVAILABLE;
                    StockLot lot = new StockLot(line.item().getItemId(), donationId,
                            line.quantity(), line.quantity(), line.expiryDate(), initialStatus);
                    stockLotDAO.addLot(connection, lot);
                }
                connection.commit();
                return stockLotDAO.getLotsByDonation(donationId);
            } catch (SQLException | RuntimeException e) {
                rollbackQuietly(connection, e);
                throw e;
            }
        }
    }

    public StockLot receiveExpectedDonation(Account staff, int donationId) throws SQLException {
        return receiveExpectedDonationLots(staff, donationId).get(0);
    }

    public StockLot receiveExpectedDonation(Account staff, int donationId, int itemId,
                                            int quantity, String expiryDate) throws SQLException {
        return receiveExpectedDonationLots(staff, donationId,
                List.of(new DonationItemLine(itemId, quantity, expiryDate))).get(0);
    }

    public List<DonationDelivery> getPendingDonations(Account staff) throws SQLException {
        requireInventoryManager(staff);
        return donationDAO.getByStatus(DonationStatus.EXPECTED);
    }

    public List<StockLot> getLotsByDonation(Account account, int donationId) throws SQLException {
        requireLoggedIn(account);
        DonationDelivery donation = donationDAO.getById(donationId)
                .orElseThrow(() -> new IllegalArgumentException("Donation does not exist."));
        boolean ownerDonor = account.getRole() == Role.DONOR
                && donation.getDonorAccountId() != null
                && donation.getDonorAccountId() == account.getAccountId();
        boolean manager = account.getRole() == Role.COORDINATOR || account.getRole() == Role.WAREHOUSE_STAFF;
        if (!ownerDonor && !manager) {
            throw new SecurityException("You are not allowed to view lots for this donation.");
        }
        syncExpiredLots();
        return stockLotDAO.getLotsByDonation(donationId);
    }

    public List<StockLot> getAllLots(Account staff) throws SQLException {
        requireInventoryManager(staff);
        syncExpiredLots();
        return stockLotDAO.getAllLots();
    }

    public List<StockLot> getLotsByItem(Account staff, int itemId) throws SQLException {
        requireInventoryManager(staff);
        syncExpiredLots();
        return stockLotDAO.getLotsByItem(itemId);
    }

    public void updateLotStatus(Account staff, int lotId, LotStatus status) throws SQLException {
        requireInventoryManager(staff);
        if (status == null) {
            throw new IllegalArgumentException("Lot status is required.");
        }
        if (status == LotStatus.EXPIRED) {
            throw new IllegalArgumentException("Lot expiration is handled automatically based on the expiry date.");
        }
        syncExpiredLots();
        StockLot lot = stockLotDAO.getById(lotId)
                .orElseThrow(() -> new IllegalArgumentException("Stock lot does not exist."));
        if (status == LotStatus.AVAILABLE) {
            if (lot.getQuantityOnHand() <= 0) {
                throw new IllegalArgumentException("A depleted lot with zero quantity cannot be marked AVAILABLE.");
            }
            if (lot.isExpiredOn(LocalDate.now())) {
                throw new IllegalArgumentException("An expired lot cannot be marked AVAILABLE.");
            }
        } else if (lot.getReservedQuantity() > 0) {
            throw new IllegalArgumentException(
                    "This lot has active reservations and cannot be marked " + status.name() + ".");
        }
        stockLotDAO.updateStatus(lotId, status);
    }

    // ---- Handoff Contract for Teammate 4 (Allocation & Reservations) -----------------------

    /**
     * Returns AVAILABLE, non-expired lots with positive usable quantity, ordered by expiry date (FEFO).
     */
    public List<StockLot> getUsableLotsByItem(int itemId) throws SQLException {
        syncExpiredLots();
        return stockLotDAO.getUsableLotsByItem(itemId, LocalDate.now().toString());
    }

    public int getTotalUsableQuantity(int itemId) throws SQLException {
        int total = 0;
        for (StockLot lot : getUsableLotsByItem(itemId)) {
            total += lot.getUsableQuantity();
        }
        return total;
    }

    public Map<Integer, Integer> getUsableStockByItem() throws SQLException {
        syncExpiredLots();
        return stockLotDAO.getUsableStockByItem(LocalDate.now().toString());
    }

    private void syncExpiredLots() throws SQLException {
        stockLotDAO.markExpiredLots(LocalDate.now().toString());
    }

    private static boolean isExpiredDate(String normalizedExpiry) {
        return normalizedExpiry != null && LocalDate.parse(normalizedExpiry).isBefore(LocalDate.now());
    }

    private void validateItem(SupplyItem item) {
        if (item == null) {
            throw new IllegalArgumentException("Supply item cannot be null.");
        }
        if (item.getItemName() == null || item.getItemName().isBlank()) {
            throw new IllegalArgumentException("Item name is required.");
        }
        if (item.getCategory() == null || item.getCategory().isBlank()) {
            throw new IllegalArgumentException("Item category is required.");
        }
        if (item.getUnit() == null || item.getUnit().isBlank()) {
            throw new IllegalArgumentException("Item unit is required.");
        }
    }

    private record ValidatedLine(SupplyItem item, int quantity, String expiryDate) {
    }

    private List<ValidatedLine> validateLines(List<DonationItemLine> lines, boolean rejectPastExpiry)
            throws SQLException {
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("Add at least one supply item to the donation.");
        }
        List<ValidatedLine> validated = new ArrayList<>(lines.size());
        LocalDate today = LocalDate.now();
        for (DonationItemLine line : lines) {
            if (line == null) {
                throw new IllegalArgumentException("Donation item line cannot be null.");
            }
            if (line.quantity() <= 0) {
                throw new IllegalArgumentException("Quantity must be greater than zero.");
            }
            SupplyItem item = supplyItemDAO.getById(line.itemId())
                    .orElseThrow(() -> new IllegalArgumentException("Selected supply item does not exist."));
            if (!item.isActive()) {
                throw new IllegalArgumentException(
                        "Supply item '" + item.getItemName() + "' is inactive.");
            }
            String normalizedExpiry = normalizeExpiryDate(line.expiryDate());
            requireExpiryIfNeeded(item, normalizedExpiry);
            if (rejectPastExpiry && normalizedExpiry != null && LocalDate.parse(normalizedExpiry).isBefore(today)) {
                throw new IllegalArgumentException("Expiry date cannot be in the past.");
            }
            validated.add(new ValidatedLine(item, line.quantity(), normalizedExpiry));
        }
        return validated;
    }

    private static void requireExpiryIfNeeded(SupplyItem item, String normalizedExpiry) {
        if (item.requiresExpiry() && normalizedExpiry == null) {
            throw new IllegalArgumentException("Expiry date is required for " + item.getItemName() + ".");
        }
    }

    private static String normalizeExpiryDate(String expiryDate) {
        if (expiryDate == null || expiryDate.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(expiryDate.trim()).toString();
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid expiry date. Use yyyy-MM-dd.");
        }
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    private static void rollbackQuietly(Connection connection, Throwable error) {
        try {
            connection.rollback();
        } catch (SQLException rollbackError) {
            error.addSuppressed(rollbackError);
        }
    }
}
