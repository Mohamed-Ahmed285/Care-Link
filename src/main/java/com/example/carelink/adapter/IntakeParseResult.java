package com.example.carelink.adapter;

import com.example.carelink.model.PartnerIntakeRecord;

public final class IntakeParseResult {

    private final String reference;
    private final String rawText;
    private final PartnerIntakeRecord record;
    private final String error;

    private IntakeParseResult(String reference, String rawText, PartnerIntakeRecord record, String error) {
        this.reference = reference;
        this.rawText = rawText;
        this.record = record;
        this.error = error;
    }

    public static IntakeParseResult accepted(String rawText, PartnerIntakeRecord record) {
        return new IntakeParseResult(record.getExternalId(), rawText, record, null);
    }

    public static IntakeParseResult rejected(String reference, String rawText, String error) {
        return new IntakeParseResult(reference, rawText, null, error);
    }

    public boolean isAccepted() { return record != null; }
    public String getReference() { return reference; }
    public String getRawText() { return rawText; }
    public PartnerIntakeRecord getRecord() { return record; }
    public String getError() { return error; }
}
