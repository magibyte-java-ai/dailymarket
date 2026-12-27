package com.dailymarket.cart.service;

import com.dailymarket.cart.client.ClientModels.Choice;
import com.dailymarket.cart.client.ClientModels.OptionGroup;
import com.dailymarket.cart.client.ClientModels.ProductSnapshot;
import com.dailymarket.cart.client.ClientModels.Variant;
import com.dailymarket.cart.domain.CartLine;
import com.dailymarket.platform.error.ApiException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure matching of cart choices against a catalogue snapshot: variant by code (or id), cut = a choice of a
 * single-choice option group, add-ons = choices of multi-choice groups. Inputs may be codes or (translated) labels;
 * the cart stores codes so keys don't depend on the language.
 */
public final class CatalogMatch {

    private CatalogMatch() {}

    public record GroupChoice(OptionGroup group, Choice choice) {}

    public record Chosen(Variant variant, String cut, List<String> addons) {}

    /** A cart line priced against the snapshot; {@code problem} is set when it can't be bought as is. */
    public record Priced(CartLine line, ProductSnapshot product, Variant variant, GroupChoice cut, List<GroupChoice> addons,
                         BigDecimal unitPrice, BigDecimal optionsExtra, BigDecimal lineTotal, String problem) {
        public boolean priced() {
            return problem == null && lineTotal != null;
        }
    }

    /** Validates an add/update request. Throws 400 for unknown sizes or options. */
    public static Chosen choose(ProductSnapshot p, String variantInput, String cutInput, List<String> addonInputs) {
        Variant v = variant(p, variantInput);
        if (v == null) {
            List<Variant> vs = p.variants() == null ? List.of() : p.variants();
            if (variantInput == null || variantInput.isBlank()) {
                throw ApiException.validation("variantId", "Pick a size: " + String.join(", ", vs.stream().map(Variant::code).toList()));
            }
            throw ApiException.validation("variantId", "Unknown size " + variantInput);
        }
        String cut = null;
        if (cutInput != null && !cutInput.isBlank()) {
            GroupChoice gc = find(p, cutInput, true);
            if (gc == null) throw ApiException.validation("cut", "Unknown option " + cutInput);
            cut = gc.choice().code();
        }
        List<String> addons = new ArrayList<>();
        if (addonInputs != null) {
            for (String a : addonInputs) {
                if (a == null || a.isBlank()) continue;
                GroupChoice gc = find(p, a, false);
                if (gc == null) throw ApiException.validation("addons", "Unknown add-on " + a);
                if (!addons.contains(gc.choice().code())) addons.add(gc.choice().code());
            }
        }
        return new Chosen(v, cut, addons);
    }

    static Variant variant(ProductSnapshot p, String input) {
        List<Variant> vs = p.variants() == null ? List.of() : p.variants();
        if (input == null || input.isBlank()) return vs.size() == 1 ? vs.get(0) : null;
        return vs.stream().filter(v -> input.equalsIgnoreCase(v.code()) || input.equals(String.valueOf(v.variantId())))
                .findFirst().orElse(null);
    }

    static GroupChoice find(ProductSnapshot p, String input, boolean single) {
        if (p.optionGroups() == null) return null;
        for (OptionGroup g : p.optionGroups()) {
            if (g.single() != single || g.choices() == null) continue;
            for (Choice c : g.choices()) {
                if (input.equalsIgnoreCase(c.code()) || input.equalsIgnoreCase(c.label())) return new GroupChoice(g, c);
            }
        }
        return null;
    }

    /** Prices a stored line: (variant price + options) × qty. */
    public static Priced price(CartLine line, ProductSnapshot p) {
        if (p == null) return new Priced(line, null, null, null, List.of(), null, null, null, "PRODUCT_UNAVAILABLE");
        Variant v = variant(p, line.variant());
        GroupChoice cut = line.cut() == null ? null : find(p, line.cut(), true);
        List<GroupChoice> addons = new ArrayList<>();
        boolean missingOption = line.cut() != null && cut == null;
        for (String a : line.addonList()) {
            GroupChoice gc = find(p, a, false);
            if (gc == null) missingOption = true;
            else addons.add(gc);
        }
        String problem = !p.isActive() ? "PRODUCT_UNAVAILABLE" : v == null || v.price() == null ? "VARIANT_UNAVAILABLE"
                : missingOption ? "OPTION_UNAVAILABLE" : null;
        if (v == null || v.price() == null) return new Priced(line, p, v, cut, addons, null, null, null, problem);
        BigDecimal extra = BigDecimal.ZERO;
        if (cut != null) extra = extra.add(nz(cut.choice().price()));
        for (GroupChoice gc : addons) extra = extra.add(nz(gc.choice().price()));
        BigDecimal unit = v.price();
        BigDecimal total = unit.add(extra).multiply(BigDecimal.valueOf(line.qty())).setScale(2, java.math.RoundingMode.HALF_UP);
        return new Priced(line, p, v, cut, addons, unit, extra, total, problem);
    }

    static boolean sameVariant(Variant a, Variant b) {
        return a != null && b != null && Objects.equals(a.variantId(), b.variantId());
    }

    private static BigDecimal nz(BigDecimal b) {
        return b == null ? BigDecimal.ZERO : b;
    }
}
