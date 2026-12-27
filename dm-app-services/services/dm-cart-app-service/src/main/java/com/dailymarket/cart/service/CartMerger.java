package com.dailymarket.cart.service;

import com.dailymarket.cart.domain.CartData;
import com.dailymarket.cart.domain.CartLine;
import com.dailymarket.cart.domain.CartMeta;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Guest → customer cart merge rules (the reference for {@code scripts/merge-into-customer.lua}, which applies the same rules
 * atomically on the customer's key; RedisCartStore#mergeInto has the cluster-safe steps). New lines are capped too:
 * <ul>
 *   <li>a guest line the customer doesn't have is copied as is;</li>
 *   <li>the same line (same key) adds the quantities, capped at the per-line maximum;</li>
 *   <li>the customer's coupon wins; the guest's coupon is kept only if the customer has none;</li>
 *   <li>the customer's meta otherwise wins; a customer cart without meta takes the guest's, owned by the customer.</li>
 * </ul>
 */
public final class CartMerger {

    private CartMerger() {}

    public record Result(List<CartLine> lines, CartMeta meta) {}

    public static Result merge(CartData guest, CartData customer, long customerId, int maxQty) {
        List<CartLine> out = new ArrayList<>();
        for (CartLine g : guest.lines()) {
            CartLine mine = customer.line(g.key());
            out.add(mine == null ? g.withQty(Math.min(maxQty, g.qty())) : mine.withQty(Math.min(maxQty, mine.qty() + g.qty())));
        }
        CartMeta meta;
        if (!customer.exists() || customer.meta() == CartMeta.EMPTY || customer.meta().equals(CartMeta.EMPTY)) {
            CartMeta gm = guest.meta();
            meta = new CartMeta(customerId, gm.couponCode(), gm.subDefault(), gm.usePoints(), gm.useWallet(), gm.postcode(), Instant.now());
        } else {
            CartMeta cm = customer.meta();
            String coupon = cm.couponCode() != null ? cm.couponCode() : guest.meta().couponCode();
            meta = new CartMeta(customerId, coupon, cm.subDefault(), cm.usePoints(), cm.useWallet(), cm.postcode(), Instant.now());
        }
        return new Result(out, meta);
    }
}
