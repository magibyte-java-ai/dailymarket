package com.dailymarket.catalog.service;

import com.dailymarket.catalog.client.InventoryClient;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Stock numbers from dm-inventory-app-service, per size, as the shop and the admin show them (prototype Variant.stock).
 * Packs have stock per size (units). Weighed products share one pool in grams: a size's stock is how many of that
 * weight the pool still holds. When inventory can't be reached the result is "unknown": callers then treat every
 * active size as available, as before stock was shown.
 */
@Service
public class StockService {

    /** A size to look up: database ids, and grams for weighed products (null for packs). */
    public record Size(Long productId, Long variantId, String code, Integer grams, boolean weighed) {}

    /** Stock per product: variant id → units; {@code known} false when inventory was unavailable. */
    public record Stock(boolean known, Map<Long, Integer> byVariant) {
        public static final Stock UNKNOWN = new Stock(false, Map.of());

        public Integer of(Long variantId) {
            return known ? byVariant.getOrDefault(variantId, 0) : null;
        }

        /** In stock: any size has stock, or (unknown) any size exists. */
        public boolean inStock(boolean hasActiveSize) {
            return known ? byVariant.values().stream().anyMatch(n -> n > 0) : hasActiveSize;
        }

        /** Total like Admin › Products (prototype totalStock): sum of packs, or the best weighed size. */
        public int total(boolean weighed) {
            if (!known) return 0;
            return weighed ? byVariant.values().stream().mapToInt(Integer::intValue).max().orElse(0)
                    : byVariant.values().stream().mapToInt(Integer::intValue).sum();
        }

        /** Biggest size's stock (prototype stockOf, the low-stock check). */
        public int max() {
            return known ? byVariant.values().stream().mapToInt(Integer::intValue).max().orElse(0) : 0;
        }
    }

    private final InventoryClient inventory;

    public StockService(InventoryClient inventory) {
        this.inventory = inventory;
    }

    public Map<Long, Stock> stock(Collection<Size> sizes) {
        if (sizes == null || sizes.isEmpty()) return Map.of();
        List<Size> list = new ArrayList<>(sizes);
        List<InventoryClient.Line> lines = list.stream()
                .map(s -> new InventoryClient.Line(s.productId(), s.variantId(), 1, s.weighed() ? s.grams() : null))
                .toList();
        List<InventoryClient.Availability> answers = inventory.availability(lines);
        Map<Long, Stock> out = new HashMap<>();
        if (answers == null) {
            list.forEach(s -> out.put(s.productId(), Stock.UNKNOWN));
            return out;
        }
        Map<Long, Map<Long, Integer>> by = new LinkedHashMap<>();
        for (int i = 0; i < list.size(); i++) {
            Size s = list.get(i);
            by.computeIfAbsent(s.productId(), k -> new LinkedHashMap<>()).put(s.variantId(), units(s, answers.get(i)));
        }
        by.forEach((pid, m) -> out.put(pid, new Stock(true, m)));
        return out;
    }

    /** Units of this size: pack counts as they are; a grams pool divided by the size's weight. */
    static int units(Size s, InventoryClient.Availability a) {
        if (a == null) return 0;
        int available = Math.max(0, a.available());
        if ("gram".equals(a.unit()) && s.grams() != null && s.grams() > 0) return available / s.grams();
        return available;
    }
}
