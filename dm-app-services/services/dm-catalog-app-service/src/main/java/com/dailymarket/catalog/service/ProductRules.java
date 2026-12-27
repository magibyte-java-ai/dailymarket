package com.dailymarket.catalog.service;

import com.dailymarket.catalog.dto.ProductInput;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The product editor's rules, with the same field keys and messages as the frontend (lib/product.ts
 * validateProductInput / buildSizes) so the admin form can show them next to the right field.
 */
public final class ProductRules {

    public static final int MAX_PHOTOS = 8;
    public static final int MAX_ROWS = 20;

    private ProductRules() {}

    /** A size ready to save. {@code compareAt} and {@code active} only for fixed sizes. */
    public record Size(String code, String label, Integer grams, BigDecimal price, int stock, boolean pricePoint,
                       BigDecimal compareAt, boolean active) {}

    /**
     * field → message; empty when valid.
     * @param subcategoriesByCategory category slug → its subcategory slugs (the catalogue's tree)
     */
    public static Map<String, String> validate(ProductInput p, Map<String, Set<String>> subcategoriesByCategory, boolean requirePhoto) {
        Map<String, String> e = new LinkedHashMap<>();
        String name = p.name() == null ? "" : p.name().trim();
        if (name.length() < 3) e.put("name", "Name is required (3+ characters).");
        List<String> images = p.images() == null ? List.of() : p.images();
        if (requirePhoto && images.isEmpty()) e.put("images", "Add at least one product photo.");
        Set<String> subs = p.category() == null ? null : subcategoriesByCategory.get(p.category().trim().toLowerCase(Locale.ROOT));
        if (subs == null) e.put("category", "Choose a category.");
        else if (p.subcategory() == null || !subs.contains(p.subcategory().trim().toLowerCase(Locale.ROOT))) e.put("subcategory", "Choose a subcategory.");
        if (images.size() > MAX_PHOTOS) e.put("images", "Up to " + MAX_PHOTOS + " photos.");
        List<ProductInput.VariantInput> variants = p.variants() == null ? List.of() : p.variants();
        if (variants.isEmpty()) e.put("variants", "Add at least one size.");
        if (variants.size() > MAX_ROWS) e.put("variants", "Up to " + MAX_ROWS + " sizes.");
        boolean weighed = Boolean.TRUE.equals(p.weighed());
        if (weighed) {
            int opts = p.maxOptions() == null ? WeightRules.MAX_OPTIONS : p.maxOptions();
            if (opts < 1 || opts > WeightRules.MAX_OPTIONS) e.put("maxOptions", "Options must be 1–20.");
            int start = variants.stream().map(ProductInput.VariantInput::grams).filter(Objects::nonNull).min(Integer::compare).orElse(0);
            int last = start + (opts - 1) * WeightRules.STEP;
            Set<Integer> seen = new HashSet<>();
            for (int i = 0; i < variants.size(); i++) {
                ProductInput.VariantInput v = variants.get(i);
                int n = i + 1;
                Integer g = v.grams();
                if (g == null || g < WeightRules.MIN_GRAMS || g > WeightRules.MAX_GRAMS || g % WeightRules.STEP != 0) {
                    e.put("variants." + i + ".grams", "Weight " + n + ": use 50 g steps (50–10,000 g).");
                } else if (!seen.add(g)) {
                    e.put("variants." + i + ".grams", "Weight " + n + ": " + WeightRules.label(g) + " is already listed.");
                } else if (g > last) {
                    e.put("variants." + i + ".grams", "Weight " + n + ": the last option is " + WeightRules.label(last)
                            + ". Increase the number of options or lower this weight.");
                }
                if (!positive(v.price())) e.put("variants." + i + ".price", "Weight " + n + ": price must be more than 0.");
                if (v.stock() == null || v.stock() < 0) e.put("variants." + i + ".stock", "Weight " + n + ": stock must be a whole number.");
            }
        } else {
            Set<String> ids = new HashSet<>();
            for (int i = 0; i < variants.size(); i++) {
                ProductInput.VariantInput v = variants.get(i);
                int n = i + 1;
                if (v.label() == null || v.label().isBlank()) e.put("variants." + i + ".label", "Size " + n + ": label is required.");
                if (!positive(v.price())) e.put("variants." + i + ".price", "Size " + n + ": price must be more than 0.");
                if (v.stock() == null || v.stock() < 0) e.put("variants." + i + ".stock", "Size " + n + ": stock must be a whole number.");
                String id = slugify(v.label() == null ? "" : v.label(), 48);
                if (id.isEmpty()) id = "size-" + n;
                if (!ids.add(id)) e.put("variants." + i + ".label", "Each size needs a different label.");
                if (v.compareAt() != null && positive(v.price()) && v.compareAt().compareTo(v.price()) <= 0) {
                    e.put("variants." + i + ".compareAt", "Size " + n + ": was-price must be higher than the price.");
                }
            }
        }
        ProductInput.VariantInput first = weighed
                ? variants.stream().filter(v -> v.grams() != null).min(Comparator.comparingInt(ProductInput.VariantInput::grams)).orElse(null)
                : variants.isEmpty() ? null : variants.getFirst();
        if (p.compareAt() != null && first != null && first.price() != null && p.compareAt().compareTo(first.price()) <= 0) {
            e.put("compareAt", "Compare-at price must be higher than the first size's price.");
        }
        if (p.optionGroups() != null) {
            for (ProductInput.OptionGroupInput g : p.optionGroups()) {
                for (ProductInput.ChoiceInput c : g.choices() == null ? List.<ProductInput.ChoiceInput>of() : g.choices()) {
                    if (c.price() == null || c.price().signum() < 0) e.put("optionGroups", "“" + c.label() + "” price must be 0 or more.");
                }
            }
        }
        if (p.status() != null && !List.of("active", "draft", "archived").contains(p.status())) e.put("status", "Status is active, draft or archived.");
        return e;
    }

    /**
     * The sizes to save. Weighed: the price points expanded into 50 g steps (ids kept by weight). Fixed: one size
     * per row, its id made from the label (made unique).
     * @param currentIdsByGrams the product's current weighed size ids by weight
     */
    public static List<Size> sizes(ProductInput p, Map<Integer, String> currentIdsByGrams) {
        List<ProductInput.VariantInput> variants = p.variants() == null ? List.of() : p.variants();
        List<Size> out = new ArrayList<>();
        if (Boolean.TRUE.equals(p.weighed())) {
            List<WeightRules.Point> points = variants.stream()
                    .map(v -> new WeightRules.Point(validCode(v.id()) ? v.id() : currentIdsByGrams.get(v.grams()), v.grams(), money(v.price()),
                            v.stock() == null ? 0 : v.stock()))
                    .toList();
            for (WeightRules.Size s : WeightRules.expand(points, p.maxOptions(), currentIdsByGrams)) {
                out.add(new Size(s.id(), s.label(), s.grams(), s.price(), s.stock(), s.pricePoint(), null, true));
            }
            return out;
        }
        Set<String> used = new HashSet<>();
        for (int i = 0; i < variants.size(); i++) {
            ProductInput.VariantInput v = variants.get(i);
            String code = slugify(v.label() == null ? "" : v.label(), 48);
            if (code.isEmpty()) code = validCode(v.id()) ? v.id() : "size-" + (i + 1);
            while (used.contains(code)) code = code + "-" + (i + 1);
            used.add(code);
            out.add(new Size(code, v.label().trim(), v.grams(), money(v.price()), v.stock() == null ? 0 : v.stock(), true,
                    v.compareAt() == null ? null : money(v.compareAt()), v.active() == null || v.active()));
        }
        return out;
    }

    /** "Fresh Pomfret | Ikan Bawal" → "fresh-pomfret-ikan-bawal" (frontend slugify). */
    public static String slugify(String s, int max) {
        String out = Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFKD).toLowerCase(Locale.ROOT)
                .replaceAll("[^\\w\\s-]", "").trim()
                .replaceAll("[\\s_]+", "-").replaceAll("-+", "-").replaceAll("(^-|-$)", "");
        out = out.replaceAll("[^a-z0-9-]", "");
        return out.length() > max ? out.substring(0, max).replaceAll("-+$", "") : out;
    }

    /** A unique id from a label: "fish-balls", "fish-balls-2"… */
    public static String uniqueId(String label, java.util.function.Predicate<String> taken, String fallback) {
        String base = slugify(label, 40);
        if (base.isEmpty()) base = fallback;
        String id = base;
        for (int n = 2; taken.test(id); n++) id = base + "-" + n;
        return id;
    }

    static boolean validCode(String code) {
        return code != null && code.matches("^[a-z0-9-]+$");
    }

    private static boolean positive(BigDecimal b) {
        return b != null && b.signum() > 0;
    }

    static BigDecimal money(BigDecimal b) {
        return b == null ? null : b.setScale(2, RoundingMode.HALF_UP);
    }
}
