package com.example.carelink.model;

import java.util.Map;

/**
 * Composite pattern - COMPONENT interface.
 * Represents either an individual SupplyItem (Leaf) or a nested AidKit (Composite).
 */
public interface KitComponent {

    String getName();

    boolean isKit();

    /**
     * Expands this component into flattened leaf SupplyItem quantities multiplied by {@code multiplier}.
     */
    Map<SupplyItem, Integer> expand(int multiplier);

    /**
     * Returns the total count of leaf item units across the hierarchy.
     */
    int getTotalUnitCount(int multiplier);

    /**
     * Returns a formatted indented tree representation for previewing kit structure.
     */
    String describe(int indent, int multiplier);
}
