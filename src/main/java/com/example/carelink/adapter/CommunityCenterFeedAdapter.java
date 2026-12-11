package com.example.carelink.adapter;

import com.example.carelink.model.CommunityCenterRawRecord;
import com.example.carelink.model.PartnerIntakeRecord;

import java.util.ArrayList;
import java.util.List;

//Adapter pattern - ADAPTER #2
public class CommunityCenterFeedAdapter implements PartnerIntakeSource {

    private static final String SOURCE = "COMMUNITY_CENTER";

    private final CommunityCenterFeed feed;

    public CommunityCenterFeedAdapter(CommunityCenterFeed feed) {
        this.feed = feed;
    }

    @Override
    public List<IntakeParseResult> readRecords() {
        List<IntakeParseResult> results = new ArrayList<>();
        for (String line : feed.lines()) {
            String reference = line.split("\\|", 2)[0].trim();
            try {
                CommunityCenterRawRecord raw = feed.decode(line);
                results.add(IntakeParseResult.accepted(line, translate(raw)));
            } catch (IllegalArgumentException e) {
                results.add(IntakeParseResult.rejected(reference.isEmpty() ? null : reference, line, e.getMessage()));
            }
        }
        return results;
    }

    private PartnerIntakeRecord translate(CommunityCenterRawRecord raw) {
        String type = IntakeNormalizer.requestType(required(raw.getCaseCategory(), "caseCategory"));
        int priority = IntakeNormalizer.inRange(IntakeNormalizer.wholeNumber(required(raw.getPriorityLevel(), "priorityLevel"), "Priority"),
                1, 5, "Priority");
        int quantity = IntakeNormalizer.positive(IntakeNormalizer.wholeNumber(required(raw.getRequestedAmount(), "requestedAmount"),
                        "Requested amount"), "Requested amount");

        return new PartnerIntakeRecord(SOURCE, required(raw.getCaseId(), "caseId"),
                required(raw.getPartnerName(), "partnerName"),
                IntakeNormalizer.partnerType(required(raw.getPartnerType(), "partnerType")),
                required(raw.getRecipient(), "recipient"),
                IntakeNormalizer.phone(required(raw.getPhoneNumber(), "phoneNumber")),
                type,
                6 - priority,
                required(raw.getLocation(), "location"),
                required(raw.getNotes(), "details"),
                required(raw.getRequestedItem(), "requestedItem"),
                quantity,
                IntakeNormalizer.unit(required(raw.getMeasure(), "measure")),
                IntakeNormalizer.isColdCategory(raw.getCaseCategory()));
    }

    private String required(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required field: " + field);
        }
        return value;
    }

    @Override
    public String getSourceName() {
        return SOURCE;
    }
}
