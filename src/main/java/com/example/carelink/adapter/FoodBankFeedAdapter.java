package com.example.carelink.adapter;

import com.example.carelink.model.PartnerIntakeRecord;

import java.util.ArrayList;
import java.util.List;

//Adapter pattern - ADAPTER 1
public class FoodBankFeedAdapter implements PartnerIntakeSource {

    private static final String SOURCE = "FOOD_BANK";
    private final FoodBankFeed feed;

    public FoodBankFeedAdapter(FoodBankFeed feed) {
        this.feed = feed;
    }

    @Override
    public List<IntakeParseResult> readRecords() {
        List<IntakeParseResult> results = new ArrayList<>();
        for (FoodBankFeed.Entry entry : feed.entries()) {
            String reference = entry.get("id");
            if (entry.error() != null) {
                results.add(IntakeParseResult.rejected(reference, entry.raw(), entry.error()));
                continue;
            }
            try {
                results.add(IntakeParseResult.accepted(entry.raw(), translate(entry)));
            } catch (IllegalArgumentException e) {
                results.add(IntakeParseResult.rejected(reference, entry.raw(), e.getMessage()));
            }
        }
        return results;
    }

    private PartnerIntakeRecord translate(FoodBankFeed.Entry e) {
        String type = IntakeNormalizer.requestType(required(e, "requestType"));
        String storage = e.get("storage");
        boolean cold = storage != null && storage.trim().equalsIgnoreCase("COLD");
        if (cold && !IntakeNormalizer.FOOD.equals(type)) {
            throw new IllegalArgumentException("Only food requests can require cold storage.");
        }
        int urgency = IntakeNormalizer.inRange(IntakeNormalizer.wholeNumber(required(e, "urgency"), "Urgency"), 1, 5, "Urgency");
        int quantity = IntakeNormalizer.positive(IntakeNormalizer.wholeNumber(required(e, "quantity"), "Quantity"), "Quantity");

        return new PartnerIntakeRecord(SOURCE,
                required(e, "id"), required(e, "partnerName"),
                IntakeNormalizer.partnerType(required(e, "partnerType")),
                required(e, "requesterName"),
                IntakeNormalizer.phone(required(e, "phone")),
                type, urgency, required(e, "address"),
                required(e, "details"), required(e, "itemName"),
                quantity, IntakeNormalizer.unit(required(e, "unit")), cold);
    }

    private String required(FoodBankFeed.Entry e, String key) {
        String value = e.get(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required field: " + key);
        }
        return value;
    }

    @Override
    public String getSourceName() {
        return SOURCE;
    }
}
