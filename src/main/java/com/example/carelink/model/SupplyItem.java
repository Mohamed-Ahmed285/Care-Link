package com.example.carelink.model;

import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Composite pattern - LEAF.
 * Represents an individual supply item in the warehouse catalog.
 */
public class SupplyItem implements KitComponent {

    private int itemId;
    private String itemName;
    private String category;
    private String unit;
    private String description;
    private boolean active;
    private boolean requiresExpiry;

    public SupplyItem(String itemName, String category, String unit, String description) {
        this(0, itemName, category, unit, description, true, false);
    }

    public SupplyItem(String itemName, String category, String unit, String description, boolean requiresExpiry) {
        this(0, itemName, category, unit, description, true, requiresExpiry);
    }

    public SupplyItem(int itemId, String itemName, String category, String unit, String description, boolean active) {
        this(itemId, itemName, category, unit, description, active, false);
    }

    public SupplyItem(int itemId, String itemName, String category, String unit, String description,
                      boolean active, boolean requiresExpiry) {
        this.itemId = itemId;
        this.itemName = itemName;
        this.category = category;
        this.unit = unit;
        this.description = description;
        this.active = active;
        this.requiresExpiry = requiresExpiry;
    }

    public int getItemId() {
        return itemId;
    }

    public void setItemId(int itemId) {
        this.itemId = itemId;
    }

    public String getItemName() {
        return itemName;
    }

    public void setItemName(String itemName) {
        this.itemName = itemName;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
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

    public boolean requiresExpiry() {
        return requiresExpiry;
    }

    public void setRequiresExpiry(boolean requiresExpiry) {
        this.requiresExpiry = requiresExpiry;
    }

    @Override
    public String getName() {
        return itemName;
    }

    @Override
    public boolean isKit() {
        return false;
    }

    @Override
    public Map<SupplyItem, Integer> expand(int multiplier) {
        if (multiplier <= 0) {
            throw new IllegalArgumentException("Quantity multiplier must be greater than zero.");
        }
        return Map.of(this, multiplier);
    }

    @Override
    public int getTotalUnitCount(int multiplier) {
        if (multiplier <= 0) {
            throw new IllegalArgumentException("Quantity multiplier must be greater than zero.");
        }
        return multiplier;
    }

    @Override
    public String describe(int indent, int multiplier) {
        return "  ".repeat(Math.max(0, indent)) + "- " + multiplier + " " + unit + " x " + itemName;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof SupplyItem other)) {
            return false;
        }
        if (itemId > 0 && other.itemId > 0) {
            return itemId == other.itemId;
        }
        String left = itemName == null ? "" : itemName.trim().toLowerCase(Locale.ROOT);
        String right = other.itemName == null ? "" : other.itemName.trim().toLowerCase(Locale.ROOT);
        return itemId == other.itemId && left.equals(right);
    }

    @Override
    public int hashCode() {
        if (itemId > 0) {
            return Integer.hashCode(itemId);
        }
        return Objects.hash(itemName == null ? "" : itemName.trim().toLowerCase(Locale.ROOT));
    }

    @Override
    public String toString() {
        return itemName + " (" + unit + ")";
    }
}
