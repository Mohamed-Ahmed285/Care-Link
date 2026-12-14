package com.example.carelink.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Composite pattern - COMPOSITE.
 * Reusable aid kit composed of SupplyItems and/or nested sub-AidKits.
 */
public class AidKit implements KitComponent {

    private int kitId;
    private String kitName;
    private String description;
    private boolean active;
    private String createdAt;
    private final List<KitComponentEntry> entries = new ArrayList<>();

    public AidKit(String kitName, String description) {
        this(0, kitName, description, true, null);
    }

    public AidKit(int kitId, String kitName, String description, boolean active, String createdAt) {
        this.kitId = kitId;
        this.kitName = kitName;
        this.description = description;
        this.active = active;
        this.createdAt = createdAt;
    }

    public int getKitId() {
        return kitId;
    }

    public void setKitId(int kitId) {
        this.kitId = kitId;
    }

    public String getKitName() {
        return kitName;
    }

    public void setKitName(String kitName) {
        this.kitName = kitName;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void addEntry(KitComponentEntry entry) {
        if (entry == null || entry.component() == null) {
            throw new IllegalArgumentException("Kit component entry cannot be null.");
        }
        if (entry.quantity() <= 0) {
            throw new IllegalArgumentException("Component quantity must be greater than zero.");
        }
        entries.add(entry);
    }

    public void addComponent(KitComponent component, int quantity) {
        addEntry(new KitComponentEntry(0, component, quantity));
    }

    public List<KitComponentEntry> getEntries() {
        return Collections.unmodifiableList(entries);
    }

    @Override
    public String getName() {
        return kitName;
    }

    @Override
    public boolean isKit() {
        return true;
    }

    @Override
    public Map<SupplyItem, Integer> expand(int multiplier) {
        if (multiplier <= 0) {
            throw new IllegalArgumentException("Kit multiplier must be greater than zero.");
        }
        Map<SupplyItem, Integer> totals = new LinkedHashMap<>();
        for (KitComponentEntry entry : entries) {
            Map<SupplyItem, Integer> childExpanded = entry.component().expand(multiplier * entry.quantity());
            for (Map.Entry<SupplyItem, Integer> itemEntry : childExpanded.entrySet()) {
                totals.merge(itemEntry.getKey(), itemEntry.getValue(), Integer::sum);
            }
        }
        return Collections.unmodifiableMap(totals);
    }

    @Override
    public int getTotalUnitCount(int multiplier) {
        if (multiplier <= 0) {
            throw new IllegalArgumentException("Kit multiplier must be greater than zero.");
        }
        int total = 0;
        for (KitComponentEntry entry : entries) {
            total += entry.component().getTotalUnitCount(multiplier * entry.quantity());
        }
        return total;
    }

    @Override
    public String describe(int indent, int multiplier) {
        StringBuilder sb = new StringBuilder();
        String prefix = "  ".repeat(Math.max(0, indent));
        sb.append(prefix).append("+ ").append(multiplier).append(" x ").append(kitName).append(" [Kit]");
        if (entries.isEmpty()) {
            sb.append("\n").append(prefix).append("  (empty)");
        } else {
            for (KitComponentEntry entry : entries) {
                sb.append("\n").append(entry.component().describe(indent + 1, multiplier * entry.quantity()));
            }
        }
        return sb.toString();
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof AidKit other)) {
            return false;
        }
        if (kitId > 0 && other.kitId > 0) {
            return kitId == other.kitId;
        }
        String left = kitName == null ? "" : kitName.trim().toLowerCase(Locale.ROOT);
        String right = other.kitName == null ? "" : other.kitName.trim().toLowerCase(Locale.ROOT);
        return kitId == other.kitId && left.equals(right);
    }

    @Override
    public int hashCode() {
        if (kitId > 0) {
            return Integer.hashCode(kitId);
        }
        return Objects.hash(kitName == null ? "" : kitName.trim().toLowerCase(Locale.ROOT));
    }

    @Override
    public String toString() {
        return kitName;
    }
}
