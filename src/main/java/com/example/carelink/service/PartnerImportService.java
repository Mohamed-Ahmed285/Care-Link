package com.example.carelink.service;

import com.example.carelink.adapter.CommunityCenterFeed;
import com.example.carelink.adapter.CommunityCenterFeedAdapter;
import com.example.carelink.adapter.FoodBankFeed;
import com.example.carelink.adapter.FoodBankFeedAdapter;
import com.example.carelink.adapter.IntakeParseResult;
import com.example.carelink.adapter.PartnerIntakeSource;
import com.example.carelink.dao.PartnerDAO;
import com.example.carelink.dao.PartnerImportDAO;
import com.example.carelink.database.DatabaseConnection;
import com.example.carelink.model.Account;
import com.example.carelink.model.PartnerIntakeRecord;
import com.example.carelink.model.PartnerOrganization;
import com.example.carelink.model.Permission;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

public class PartnerImportService {

    public static final String FOOD_BANK = "FOOD_BANK";
    public static final String COMMUNITY_CENTER = "COMMUNITY_CENTER";

    private static final Map<String, Function<String, PartnerIntakeSource>> SOURCES = Map.of(
            FOOD_BANK, text -> new FoodBankFeedAdapter(new FoodBankFeed(text)),
            COMMUNITY_CENTER, text -> new CommunityCenterFeedAdapter(new CommunityCenterFeed(text)));

    private final PartnerDAO partnerDAO;
    private final PartnerImportDAO importDAO;
    private final RequestIntakeGateway intakeGateway;
    private final PermissionService permissionService;

    public PartnerImportService(PartnerDAO partnerDAO, PartnerImportDAO importDAO, RequestIntakeGateway intakeGateway, PermissionService permissionService) {
        this.partnerDAO = partnerDAO;
        this.importDAO = importDAO;
        this.intakeGateway = intakeGateway;
        this.permissionService = permissionService;
    }

    PartnerIntakeSource createSource(String sourceType, String text) {
        Function<String, PartnerIntakeSource> factory =
                sourceType == null ? null : SOURCES.get(sourceType.toUpperCase(Locale.ROOT));
        if (factory == null) {
            throw new IllegalArgumentException("Unsupported partner source.");
        }
        return factory.apply(text);
    }

    public List<ImportOutcome> importFromText(Account currentAccount, String sourceType, String input) throws SQLException {
        permissionService.requirePermission(currentAccount, Permission.INTAKE, "Only coordinators or staff with the intake role can import partner records.");

        if (input == null || input.isBlank()) {
            throw new IllegalArgumentException("Please enter partner information.");
        }
        PartnerIntakeSource source = createSource(sourceType, input);
        List<IntakeParseResult> parsed = source.readRecords();
        if (parsed.isEmpty()) {
            throw new IllegalArgumentException("No records were found in the input.");
        }

        List<ImportOutcome> outcomes = new ArrayList<>();
        for (IntakeParseResult result : parsed) {
            outcomes.add(importOne(source.getSourceName(), result));
        }
        return outcomes;
    }

    private ImportOutcome importOne(String sourceName, IntakeParseResult result) throws SQLException {

        String reference = result.getReference();
        if (!result.isAccepted()) {
            String reason = safeError(result.getError());
            recordRejection(sourceName, result, reason);
            return new ImportOutcome(label(reference), ImportOutcome.Status.REJECTED, reason, null);
        }

        PartnerIntakeRecord record = result.getRecord();
        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);
            try {
                Optional<PartnerImportDAO.ImportRow> existing = importDAO.findImport(connection,
                        sourceName, record.getExternalId()
                );

                // A record that was already imported or is still pending
                // must not be imported again.
                if (existing.isPresent() && !"REJECTED".equals(existing.get().status())) {
                    connection.rollback();
                    return new ImportOutcome(label(record.getExternalId()), ImportOutcome.Status.DUPLICATE,
                            "Already imported earlier.", null);
                }

                int importId;
                if (existing.isPresent()) {
                    // Retry a previously rejected record.
                    importId = existing.get().importId();
                    importDAO.reopenImport(connection, importId, result.getRawText());
                } else {
                    importId = importDAO.addImport(connection, sourceName, record.getExternalId(), result.getRawText());
                }

                // Find or create the partner using the same connection.
                PartnerOrganization partner = findOrCreatePartner(connection, record);
                // Save the request using the same connection.
                int requestId = intakeGateway.submit(connection, record, partner.getPartnerId());

                // Mark the import as successful in the same transaction.
                importDAO.updateImportStatus(connection, importId, "IMPORTED", partner.getPartnerId(), null);
                // All changes are committed together.
                connection.commit();

                return new ImportOutcome(label(record.getExternalId()),
                        ImportOutcome.Status.IMPORTED, "Saved as request #" + requestId +
                        " (pending review).", requestId);

            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    e.addSuppressed(rollbackError);
                }
                String reason = safeError(e.getMessage());
                // Save the rejection after rollback, using a new connection.
                try {
                    saveFailedImport(sourceName, record.getExternalId(), result.getRawText(), reason);
                } catch (SQLException saveError) {
                    e.addSuppressed(saveError);

                    throw new SQLException("The import failed and its rejection status " + "could not be saved. Original error: " + reason, e);
                }

                return new ImportOutcome(label(record.getExternalId()), ImportOutcome.Status.REJECTED, reason, null);
            }
        }
    }

    private PartnerOrganization findOrCreatePartner(Connection connection, PartnerIntakeRecord record) throws SQLException {

        PartnerOrganization partner = partnerDAO.getPartnerByName(connection, record.getPartnerName());
        if (partner == null) {

            partner = new PartnerOrganization(record.getPartnerName(), record.getPartnerType(),
                    record.getAddress(), null, null, null);
            partnerDAO.addPartner(connection, partner);
        }
        if (!partner.isActive()) {
            throw new IllegalStateException(
                    "Partner '" + partner.getPartnerName() + "' is inactive.");
        }
        return partner;
    }

    private void saveFailedImport(String sourceName, String externalId, String rawPayload, String reason) throws SQLException {

        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {

            Optional<PartnerImportDAO.ImportRow> existing = importDAO.findImport(connection, sourceName, externalId);

            if (existing.isPresent()) {
                PartnerImportDAO.ImportRow row = existing.get();
                // Do not overwrite an import that has already succeeded.
                if ("IMPORTED".equals(row.status())) {
                    return;
                }
                int importId = row.importId();

                importDAO.reopenImport(connection, importId, rawPayload);

                importDAO.updateImportStatus(connection, importId, "REJECTED", null, reason);

            } else {

                int importId = importDAO.addImport(connection, sourceName, externalId, rawPayload);
                importDAO.updateImportStatus(connection, importId, "REJECTED", null, reason);
            }
        }
    }
    private void recordRejection(String sourceName, IntakeParseResult result, String reason) throws SQLException {
        String reference = result.getReference();

        try (Connection connection = DatabaseConnection.getInstance().getConnection()) {
            connection.setAutoCommit(false);

            try {
                if (reference == null) {

                    int importId = importDAO.addImport(connection, sourceName, null, result.getRawText());
                    importDAO.updateImportStatus(connection, importId, "REJECTED", null, reason);
                } else {
                    Optional<PartnerImportDAO.ImportRow> existing =
                            importDAO.findImport(connection, sourceName, reference);
                    if (existing.isEmpty()) {

                        int importId = importDAO.addImport(connection, sourceName, reference, result.getRawText());

                        importDAO.updateImportStatus(connection, importId, "REJECTED", null, reason);

                    } else if (!"IMPORTED".equals(existing.get().status())) {
                        int importId = existing.get().importId();

                        importDAO.reopenImport(connection, importId, result.getRawText());

                        importDAO.updateImportStatus(connection, importId, "REJECTED", null, reason);
                    }
                }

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

    private String safeError(String error) {
        if (error == null || error.isBlank()) {
            return "The record could not be imported.";
        }

        return error;
    }

    private String label(String reference) {
        return reference == null ? "(unknown id)" : reference;
    }
}