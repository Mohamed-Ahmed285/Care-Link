package com.example.carelink.service;

import com.example.carelink.dao.AidKitDAO;
import com.example.carelink.dao.SupplyItemDAO;
import com.example.carelink.model.Account;
import com.example.carelink.model.AidKit;
import com.example.carelink.model.KitComponentEntry;
import com.example.carelink.model.SupplyItem;

import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;

/**
 * Manages reusable AidKit definitions (GoF Composite pattern) and guards against circular kit nesting.
 */
public class AidKitService {

    private final AidKitDAO aidKitDAO;
    private final SupplyItemDAO supplyItemDAO;
    private final InventoryService inventoryService;

    public AidKitService(AidKitDAO aidKitDAO, SupplyItemDAO supplyItemDAO, InventoryService inventoryService) {
        this.aidKitDAO = aidKitDAO;
        this.supplyItemDAO = supplyItemDAO;
        this.inventoryService = inventoryService;
    }

    public AidKit createKit(Account staff, String kitName, String description) throws SQLException {
        InventoryService.requireInventoryManager(staff);
        if (kitName == null || kitName.isBlank()) {
            throw new IllegalArgumentException("Kit name is required.");
        }
        String trimmedName = kitName.trim();
        if (aidKitDAO.getByName(trimmedName).isPresent()) {
            throw new IllegalArgumentException("An aid kit with this name already exists.");
        }
        AidKit kit = new AidKit(trimmedName, blankToNull(description));
        aidKitDAO.addKit(kit);
        return kit;
    }

    public void updateKit(Account staff, int kitId, String kitName, String description, boolean active)
            throws SQLException {
        InventoryService.requireInventoryManager(staff);
        if (kitName == null || kitName.isBlank()) {
            throw new IllegalArgumentException("Kit name is required.");
        }
        AidKit existing = aidKitDAO.getById(kitId)
                .orElseThrow(() -> new IllegalArgumentException("Aid kit does not exist."));
        String trimmedName = kitName.trim();
        Optional<AidKit> duplicate = aidKitDAO.getByName(trimmedName);
        if (duplicate.isPresent() && duplicate.get().getKitId() != kitId) {
            throw new IllegalArgumentException("An aid kit with this name already exists.");
        }
        existing.setKitName(trimmedName);
        existing.setDescription(blankToNull(description));
        existing.setActive(active);
        aidKitDAO.updateKit(existing);
    }

    public void deleteKit(Account staff, int kitId) throws SQLException {
        InventoryService.requireInventoryManager(staff);
        aidKitDAO.getById(kitId)
                .orElseThrow(() -> new IllegalArgumentException("Aid kit does not exist."));
        List<String> parents = aidKitDAO.getParentKitNamesUsingSubKit(kitId);
        if (!parents.isEmpty()) {
            throw new IllegalArgumentException("Cannot delete this kit because it is used inside: "
                    + String.join(", ", parents) + ". Remove it from those kits first.");
        }
        aidKitDAO.deleteKit(kitId);
    }

    public int addItemToKit(Account staff, int parentKitId, int itemId, int quantity) throws SQLException {
        InventoryService.requireInventoryManager(staff);
        if (quantity <= 0) {
            throw new IllegalArgumentException("Component quantity must be greater than zero.");
        }
        aidKitDAO.getById(parentKitId)
                .orElseThrow(() -> new IllegalArgumentException("Parent aid kit does not exist."));
        SupplyItem item = supplyItemDAO.getById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Supply item does not exist."));
        if (!item.isActive()) {
            throw new IllegalArgumentException("Cannot add an inactive supply item to a kit.");
        }
        if (aidKitDAO.findExistingItemComponent(parentKitId, itemId).isPresent()) {
            throw new IllegalArgumentException("This supply item is already in the kit; update its quantity instead.");
        }
        return aidKitDAO.addItemComponent(parentKitId, itemId, quantity);
    }

    public int addSubKitToKit(Account staff, int parentKitId, int subKitId, int quantity) throws SQLException {
        InventoryService.requireInventoryManager(staff);
        if (quantity <= 0) {
            throw new IllegalArgumentException("Component quantity must be greater than zero.");
        }
        if (parentKitId == subKitId) {
            throw new IllegalArgumentException("A kit cannot contain itself.");
        }
        aidKitDAO.getById(parentKitId)
                .orElseThrow(() -> new IllegalArgumentException("Parent aid kit does not exist."));
        AidKit subKit = aidKitDAO.getById(subKitId)
                .orElseThrow(() -> new IllegalArgumentException("Sub-kit does not exist."));
        if (!subKit.isActive()) {
            throw new IllegalArgumentException("Cannot add an inactive sub-kit to a kit.");
        }
        if (aidKitDAO.findExistingSubKitComponent(parentKitId, subKitId).isPresent()) {
            throw new IllegalArgumentException("This sub-kit is already included in the kit; update its quantity instead.");
        }
        if (wouldCreateCycle(parentKitId, subKitId)) {
            throw new IllegalArgumentException(
                    "Cannot add this sub-kit because it would create a circular reference.");
        }
        return aidKitDAO.addSubKitComponent(parentKitId, subKitId, quantity);
    }

    public void updateComponentQuantity(Account staff, int componentId, int quantity) throws SQLException {
        InventoryService.requireInventoryManager(staff);
        if (quantity <= 0) {
            throw new IllegalArgumentException("Component quantity must be greater than zero.");
        }
        aidKitDAO.getComponentById(componentId)
                .orElseThrow(() -> new IllegalArgumentException("Kit component does not exist."));
        aidKitDAO.updateComponentQuantity(componentId, quantity);
    }

    public void removeComponent(Account staff, int componentId) throws SQLException {
        InventoryService.requireInventoryManager(staff);
        aidKitDAO.getComponentById(componentId)
                .orElseThrow(() -> new IllegalArgumentException("Kit component does not exist."));
        aidKitDAO.removeComponent(componentId);
    }

    public AidKit loadKitTree(int kitId) throws SQLException {
        Map<Integer, AidKit> kitsById = new HashMap<>();
        for (AidKit kit : aidKitDAO.getAllKits()) {
            kitsById.put(kit.getKitId(), kit);
        }
        if (!kitsById.containsKey(kitId)) {
            throw new IllegalArgumentException("Aid kit does not exist.");
        }
        Map<Integer, SupplyItem> itemsById = new HashMap<>();
        for (SupplyItem item : supplyItemDAO.getAllItems()) {
            itemsById.put(item.getItemId(), item);
        }
        Map<Integer, List<AidKitDAO.RawComponentRow>> rowsByParent = groupComponentsByParent();
        return assembleTree(kitId, kitsById, itemsById, rowsByParent, new HashSet<>());
    }

    public List<AidKit> getAllKits(Account staff) throws SQLException {
        InventoryService.requireInventoryManager(staff);
        return assembleAllKits(false);
    }

    /** Public read-only helper for intake and allocation workflows to list active AidKit trees. */
    public List<AidKit> getActiveKits() throws SQLException {
        return assembleAllKits(true);
    }

    private List<AidKit> assembleAllKits(boolean activeOnly) throws SQLException {
        List<AidKit> rawKits = aidKitDAO.getAllKits();
        Map<Integer, AidKit> kitsById = new HashMap<>();
        for (AidKit kit : rawKits) {
            kitsById.put(kit.getKitId(), kit);
        }
        Map<Integer, SupplyItem> itemsById = new HashMap<>();
        for (SupplyItem item : supplyItemDAO.getAllItems()) {
            itemsById.put(item.getItemId(), item);
        }
        Map<Integer, List<AidKitDAO.RawComponentRow>> rowsByParent = groupComponentsByParent();

        List<AidKit> assembled = new ArrayList<>();
        for (AidKit raw : rawKits) {
            if (!activeOnly || raw.isActive()) {
                assembled.add(assembleTree(raw.getKitId(), kitsById, itemsById, rowsByParent, new HashSet<>()));
            }
        }
        return assembled;
    }

    // ---- Handoff Contract for Teammate 3 / Teammate 4 --------------------------------------

    public Map<SupplyItem, Integer> expandKit(int kitId, int kitCount) throws SQLException {
        return loadKitTree(kitId).expand(kitCount);
    }

    public Map<Integer, Integer> expandKitToItemIds(int kitId, int kitCount) throws SQLException {
        Map<SupplyItem, Integer> expanded = expandKit(kitId, kitCount);
        Map<Integer, Integer> byId = new LinkedHashMap<>();
        for (Map.Entry<SupplyItem, Integer> entry : expanded.entrySet()) {
            byId.merge(entry.getKey().getItemId(), entry.getValue(), Integer::sum);
        }
        return byId;
    }

    public int calculateMaxAssemblableKits(int kitId) throws SQLException {
        return calculateMaxAssemblableKits(loadKitTree(kitId), inventoryService.getUsableStockByItem());
    }

    public int calculateMaxAssemblableKits(AidKit kit, Map<Integer, Integer> usableByItem) {
        Map<SupplyItem, Integer> perKit = kit.expand(1);
        if (perKit.isEmpty()) {
            return 0;
        }
        int maxKits = Integer.MAX_VALUE;
        for (Map.Entry<SupplyItem, Integer> entry : perKit.entrySet()) {
            int required = entry.getValue();
            int usable = usableByItem.getOrDefault(entry.getKey().getItemId(), 0);
            maxKits = Math.min(maxKits, usable / required);
        }
        return maxKits == Integer.MAX_VALUE ? 0 : maxKits;
    }

    private boolean wouldCreateCycle(int parentKitId, int candidateSubKitId) throws SQLException {
        Map<Integer, List<AidKitDAO.RawComponentRow>> rowsByParent = groupComponentsByParent();
        Set<Integer> visited = new HashSet<>();
        Queue<Integer> queue = new ArrayDeque<>();
        queue.add(candidateSubKitId);

        while (!queue.isEmpty()) {
            int current = queue.poll();
            if (current == parentKitId) {
                return true;
            }
            if (!visited.add(current)) {
                continue;
            }
            for (AidKitDAO.RawComponentRow row : rowsByParent.getOrDefault(current, List.of())) {
                if (row.subKitId() != null) {
                    queue.add(row.subKitId());
                }
            }
        }
        return false;
    }

    private Map<Integer, List<AidKitDAO.RawComponentRow>> groupComponentsByParent() throws SQLException {
        Map<Integer, List<AidKitDAO.RawComponentRow>> grouped = new HashMap<>();
        for (AidKitDAO.RawComponentRow row : aidKitDAO.getAllComponents()) {
            grouped.computeIfAbsent(row.parentKitId(), ignored -> new ArrayList<>()).add(row);
        }
        return grouped;
    }

    private AidKit assembleTree(int kitId, Map<Integer, AidKit> kitsById, Map<Integer, SupplyItem> itemsById,
                                Map<Integer, List<AidKitDAO.RawComponentRow>> rowsByParent, Set<Integer> visiting) {
        if (!visiting.add(kitId)) {
            throw new IllegalStateException("Circular aid kit definition detected at kit #" + kitId);
        }
        AidKit template = kitsById.get(kitId);
        AidKit kit = new AidKit(template.getKitId(), template.getKitName(),
                template.getDescription(), template.isActive(), template.getCreatedAt());

        for (AidKitDAO.RawComponentRow row : rowsByParent.getOrDefault(kitId, List.of())) {
            if (row.itemId() != null) {
                SupplyItem item = itemsById.get(row.itemId());
                if (item != null) {
                    kit.addEntry(new KitComponentEntry(row.componentId(), item, row.quantity()));
                }
            } else if (row.subKitId() != null && kitsById.containsKey(row.subKitId())) {
                AidKit childKit = assembleTree(row.subKitId(), kitsById, itemsById, rowsByParent, visiting);
                kit.addEntry(new KitComponentEntry(row.componentId(), childKit, row.quantity()));
            }
        }
        visiting.remove(kitId);
        return kit;
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
