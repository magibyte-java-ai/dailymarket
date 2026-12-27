package com.dailymarket.catalog.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Sizes of products sold by weight (port of the prototype's data.js expandWeights, frontend lib/product.ts).
 * The admin prices a few weights (the "price points", e.g. 500 g RM39 and 1 kg RM72); the shop offers
 * {@code maxOptions} sizes in 50 g steps from the first one. Steps between price points are priced on a straight
 * line between the per-gram rates and rounded to 10 sen; steps past the last point use its rate. A priced weight
 * keeps its price, stock and id; existing size ids are kept by weight so items already in carts stay valid.
 */
public final class WeightRules {

    public static final int STEP = 50;
    public static final int MAX_OPTIONS = 20;
    public static final int MIN_GRAMS = 50;
    public static final int MAX_GRAMS = 10_000;

    private WeightRules() {}

    /** A priced weight (AdminProduct.weightPoints). */
    public record Point(String id, int grams, BigDecimal price, int stock) {}

    /** One expanded size. {@code pricePoint} marks the weights the admin priced. */
    public record Size(String id, String label, int grams, BigDecimal price, int stock, boolean pricePoint) {}

    /**
     * @param points     the priced weights (any order; at least one)
     * @param maxOptions how many sizes (1–20; null or invalid → 20)
     * @param idsByGrams the product's current size ids by weight
     */
    public static List<Size> expand(List<Point> points, Integer maxOptions, Map<Integer, String> idsByGrams) {
        if (points == null || points.isEmpty()) return List.of();
        List<Point> sorted = new ArrayList<>(points);
        sorted.sort(Comparator.comparingInt(Point::grams));
        Map<Integer, String> ids = idsByGrams == null ? Map.of() : idsByGrams;
        int start = Math.max(STEP, (int) Math.round(sorted.getFirst().grams() / (double) STEP) * STEP);
        int count = Math.min(MAX_OPTIONS, Math.max(1, maxOptions == null || maxOptions < 1 ? MAX_OPTIONS : maxOptions));
        List<Size> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int g = start + i * STEP;
            Point exact = sorted.stream().filter(p -> p.grams() == g).findFirst().orElse(null);
            String fallbackId = ids.getOrDefault(g, g + "g");
            if (exact != null) {
                String id = exact.id() != null && !exact.id().isBlank() ? exact.id() : fallbackId;
                out.add(new Size(id, label(g), g, exact.price().setScale(2, RoundingMode.HALF_UP), exact.stock(), true));
            } else {
                BigDecimal price = BigDecimal.valueOf(rateAt(sorted, g) * g).setScale(1, RoundingMode.HALF_UP).setScale(2, RoundingMode.UNNECESSARY);
                out.add(new Size(fallbackId, label(g), g, price, stockAt(sorted, g), false));
            }
        }
        return out;
    }

    /** Per-gram rate at {@code g}: the first point's below it, the last point's above, linear in between. */
    static double rateAt(List<Point> sorted, int g) {
        Point first = sorted.getFirst();
        Point last = sorted.getLast();
        if (g <= first.grams()) return rate(first);
        if (g >= last.grams()) return rate(last);
        for (int i = 1; i < sorted.size(); i++) {
            Point b = sorted.get(i);
            if (b.grams() >= g) {
                Point a = sorted.get(i - 1);
                return rate(a) + (rate(b) - rate(a)) * (g - a.grams()) / (b.grams() - a.grams());
            }
        }
        return rate(last);
    }

    private static double rate(Point p) {
        return p.price().doubleValue() / p.grams();
    }

    /** Stock of the nearest priced weight at or below {@code g} (the first one when {@code g} is lighter). */
    static int stockAt(List<Point> sorted, int g) {
        int s = sorted.getFirst().stock();
        for (Point p : sorted) if (p.grams() <= g) s = p.stock();
        return s;
    }

    /** 500 → "500 g", 1000 → "1 kg", 1250 → "1.25 kg" (frontend weightLabel). */
    public static String label(int grams) {
        if (grams < 1000) return grams + " g";
        BigDecimal kg = BigDecimal.valueOf(grams).divide(BigDecimal.valueOf(1000), 2, RoundingMode.HALF_UP).stripTrailingZeros();
        return kg.toPlainString() + " kg";
    }
}
