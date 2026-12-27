package com.dailymarket.cart.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

/**
 * One line of {@code cart:{cartId}} (hash field = {@link #key()}). No prices are stored: they are read from the
 * catalogue and priced by dm-pricing-app-service on every read. {@code addons} is a comma-joined, sorted list of option
 * codes (a string, not an array, so the Lua merge script can round-trip it through cjson unchanged).
 *
 * @param product    product slug (API id)
 * @param productRef catalog product id (snapshot at add time; the internal cart and order use it)
 * @param variant    variant code ("500g")
 * @param variantRef catalog variant id
 * @param cut        single-choice option code, or null
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CartLine(String product, Long productRef, String variant, Long variantRef, String cut, String addons,
                       int qty, boolean selected, String substitution, Instant addedAt) {

    public String key() {
        return key(product, variant, cut, addonList());
    }

    public List<String> addonList() {
        return addons == null || addons.isBlank() ? List.of() : Arrays.stream(addons.split(",")).filter(s -> !s.isBlank()).toList();
    }

    public CartLine withQty(int q) {
        return new CartLine(product, productRef, variant, variantRef, cut, addons, q, selected, substitution, addedAt);
    }

    public CartLine withSelected(boolean s) {
        return new CartLine(product, productRef, variant, variantRef, cut, addons, qty, s, substitution, addedAt);
    }

    public CartLine withSubstitution(String s) {
        return new CartLine(product, productRef, variant, variantRef, cut, addons, qty, selected, s, addedAt);
    }

    /** {@code productId|variantId|cut|addons} (data-architecture §4.4), addons sorted so the same choice is one line. */
    public static String key(String product, String variant, String cut, List<String> addons) {
        return product + "|" + nz(variant) + "|" + nz(cut) + "|" + joinAddons(addons);
    }

    public static String joinAddons(List<String> addons) {
        return addons == null ? "" : String.join(",", addons.stream().filter(a -> a != null && !a.isBlank()).distinct().sorted().toList());
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
