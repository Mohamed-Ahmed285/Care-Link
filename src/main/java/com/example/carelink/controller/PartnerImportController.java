
package com.example.carelink.controller;

import com.example.carelink.dao.MockFeedDAO;
import com.example.carelink.model.Account;
import com.example.carelink.service.ImportOutcome;
import com.example.carelink.service.PartnerImportService;
import com.example.carelink.ui.UiKit;

import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

public class PartnerImportController {

    private static final String FOOD_BANK_LABEL = "Food Bank";
    private static final String COMMUNITY_CENTER_LABEL = "Community Center";

    @FXML
    private Label resultLabel;

    @FXML
    private ComboBox<String> sourceComboBox;

    @FXML
    private ComboBox<String> sampleComboBox;

    @FXML
    private TextArea inputTextArea;

    @FXML
    private TextArea resultTextArea;

    private final PartnerImportService importService;
    private final MockFeedDAO mockFeedDAO;
    private Account currentAccount;

    public PartnerImportController(PartnerImportService importService, MockFeedDAO mockFeedDAO) {
        this.importService = importService;
        this.mockFeedDAO = mockFeedDAO;
    }

    public void setCurrentAccount(Account currentAccount) {
        this.currentAccount = currentAccount;
    }

    @FXML
    private void initialize() {

        resultTextArea.setEditable(false);
        resultTextArea.setWrapText(true);
        resultTextArea.setPromptText("Import results will appear here.");
        sourceComboBox.getItems().addAll(
                FOOD_BANK_LABEL,
                COMMUNITY_CENTER_LABEL
        );

        sourceComboBox.setOnAction(event -> onSourceChanged());
        sourceComboBox.setValue(FOOD_BANK_LABEL);
        onSourceChanged();
    }

    private String sourceType() {
        return FOOD_BANK_LABEL.equals(sourceComboBox.getValue())
                ? PartnerImportService.FOOD_BANK
                : PartnerImportService.COMMUNITY_CENTER;
    }

    private void onSourceChanged() {

        if (sourceComboBox.getValue() == null) {
            return;
        }

        inputTextArea.setText(template());
        resultLabel.setText("");
        resultTextArea.clear();

        try {
            sampleComboBox.setItems(FXCollections.observableArrayList(mockFeedDAO.getLabels(sourceType())));
        } catch (SQLException e) {
            UiKit.error(e);
        }
    }

    private String template() {

        if (FOOD_BANK_LABEL.equals(sourceComboBox.getValue())) {

            return """
                    id=
                    partnerName=
                    partnerType=FOOD_BANK
                    requesterName=
                    phone=
                    requestType=FOOD
                    storage=AMBIENT
                    urgency=3
                    address=
                    details=
                    itemName=
                    quantity=1
                    unit=KG
                    """;
        }

        return """
                # One case per line, 12 fields separated by |. Priority: 1 = most urgent.
                # caseId | partnerName | partnerType | recipient | phoneNumber | caseCategory | priorityLevel | location | requestedItem | requestedAmount | measure | details
                """;
    }

    @FXML
    private void handleLoadSample() {

        String label = sampleComboBox.getValue();
        if (label == null) {
            UiKit.error(new IllegalArgumentException("Choose a sample record first."));
            return;
        }

        try {

            Map<String, String> samples = mockFeedDAO.getSamples(sourceType());
            String payload = samples.get(label);
            if (payload != null) {
                inputTextArea.setText(payload);
            }
        } catch (SQLException e) {
            UiKit.error(e);
        }
    }

    @FXML
    private void handleImport() {

        if (sourceComboBox.getValue() == null) {
            UiKit.error(new IllegalArgumentException("Please select a data source."));
            return;
        }
        try {

            List<ImportOutcome> outcomes = importService.importFromText(currentAccount, sourceType(), inputTextArea.getText());
            StringBuilder result = new StringBuilder();

            for (ImportOutcome outcome : outcomes) {
                result.append("Record: ").append(outcome.reference()).append("\n");
                result.append("Status: ").append(outcome.status()).append("\n");
                result.append("Details: ").append(outcome.message()).append("\n\n");
            }
            resultTextArea.setText(result.toString());

            long imported = outcomes.stream().filter(ImportOutcome::isImported).count();
            long duplicates = outcomes.stream().filter(o -> o.status() == ImportOutcome.Status.DUPLICATE).count();
            long rejected = outcomes.stream().filter(o -> o.status() == ImportOutcome.Status.REJECTED).count();

            boolean allGood = rejected == 0;
            resultLabel.setText(imported + " imported, " + duplicates + " already imported, " + rejected + " rejected.");

            resultLabel.setStyle(
                    "-fx-font-size: 13px; "
                            + "-fx-font-weight: bold; "
                            + "-fx-text-fill: "
                            + (allGood ? "#1C9B89" : "#B34A3C")
                            + ";"
            );

        } catch (SecurityException | IllegalArgumentException | SQLException e) {
            UiKit.error(e);
        }
    }
}
