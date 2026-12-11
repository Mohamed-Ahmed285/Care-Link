package com.example.carelink.adapter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

//Adapter pattern - ADAPTEE 1
public class FoodBankFeed {

    public static final class Entry {
        private final String raw;
        private final Map<String, String> fields;
        private final String error;

        Entry(String raw, Map<String, String> fields, String error) {
            this.raw = raw;
            this.fields = fields;
            this.error = error;
        }

        public String raw() { return raw; }
        public String get(String key) { return fields.get(key); }
        public String error() { return error; }
    }

    private final String text;

    public FoodBankFeed(String text) {
        this.text = text == null ? "" : text;
    }

    public List<Entry> entries() {
        List<Entry> entries = new ArrayList<>();
        for (String block : text.split("(?m)^---\\s*$")) {
            if (block.isBlank()) {
                continue;
            }
            Map<String, String> fields = new HashMap<>();
            String error = null;
            for (String line : block.split("\\R")) {
                if (line.isBlank()) {
                    continue;
                }
                String[] parts = line.split("=", 2);
                if (parts.length != 2 || parts[0].isBlank()) {
                    error = "Invalid line (expected key=value): " + line.trim();
                    break;
                }
                String key = parts[0].trim();
                if (fields.putIfAbsent(key, parts[1].trim()) != null) {
                    error = "Duplicate field: " + key;
                    break;
                }
            }
            entries.add(new Entry(block.trim(), fields, error));
        }
        return entries;
    }
}
