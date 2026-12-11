package com.example.carelink.adapter;

import java.util.Locale;
import java.util.Set;

/** Shared translation rules that turn each feed's vocabulary into the common one. */
final class IntakeNormalizer {

    static final String FOOD = "FOOD";
    static final String HYGIENE = "HYGIENE";
    static final String SHELTER = "SHELTER";

    private static final Set<String> FOOD_LABELS =
            Set.of("FOOD", "GROCERIES", "MEALS", "DRY FOOD", "CHILLED FOOD", "FROZEN FOOD", "REFRIGERATED FOOD");
    private static final Set<String> COLD_LABELS =
            Set.of("CHILLED FOOD", "FROZEN FOOD", "REFRIGERATED FOOD");
    private static final Set<String> HYGIENE_LABELS =
            Set.of("HYGIENE", "PERSONAL CARE", "SANITARY");
    private static final Set<String> SHELTER_LABELS =
            Set.of("SHELTER", "HOUSING", "ACCOMMODATION");

    private IntakeNormalizer() {
    }

    static String requestType(String label) {
        String key = label.trim().toUpperCase(Locale.ROOT);
        if (FOOD_LABELS.contains(key)) return FOOD;
        if (HYGIENE_LABELS.contains(key)) return HYGIENE;
        if (SHELTER_LABELS.contains(key)) return SHELTER;
        throw new IllegalArgumentException("Unknown request type '" + label + "'. Use food, hygiene or shelter.");
    }
    static boolean isColdCategory(String label) {
        return COLD_LABELS.contains(label.trim().toUpperCase(Locale.ROOT));
    }

    static String partnerType(String value) {
        String key = value.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        return key.isEmpty() ? "OTHER" : key;
    }
    static String phone(String value) {
        String trimmed = value.trim();
        String digits = trimmed.replaceAll("[^0-9]", "");
        if (digits.length() < 7 || digits.length() > 15) {
            throw new IllegalArgumentException("Phone number '" + value + "' is not valid.");
        }
        return trimmed.startsWith("+") ? "+" + digits : digits;
    }

    static int wholeNumber(String value, String fieldName) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(fieldName + " must be a whole number, but was '" + value + "'.");
        }
    }

    static int inRange(int value, int min, int max, String fieldName) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(fieldName + " must be between " + min + " and " + max + ".");
        }
        return value;
    }

    static int positive(int value, String fieldName) {
        if (value <= 0) {
            throw new IllegalArgumentException(fieldName + " must be greater than zero.");
        }
        return value;
    }

    static String unit(String value) {
        return value.trim().toUpperCase(Locale.ROOT);
    }
}
