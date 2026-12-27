package com.dailymarket.cart.support;

import com.dailymarket.cart.domain.CartData;
import com.dailymarket.cart.domain.CartLine;
import com.dailymarket.cart.domain.CartMeta;
import com.dailymarket.cart.repository.CartStore;
import com.dailymarket.cart.service.CartMerger;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Test fake of the Redis store (same semantics, merge rules from CartMerger). */
public class InMemoryCartStore implements CartStore {

    public final Map<String, Map<String, CartLine>> lines = new ConcurrentHashMap<>();
    public final Map<String, CartMeta> metas = new ConcurrentHashMap<>();
    public final Set<String> processed = new HashSet<>();

    @Override
    public CartData load(String cartId) {
        Map<String, CartLine> l = lines.get(cartId);
        CartMeta m = metas.get(cartId);
        if ((l == null || l.isEmpty()) && m == null) return CartData.empty(cartId);
        return new CartData(cartId, m, l == null ? null : l.values().stream().toList(), true);
    }

    @Override
    public void saveLine(String cartId, CartLine line) {
        lines.computeIfAbsent(cartId, k -> new LinkedHashMap<>()).put(line.key(), line);
    }

    @Override
    public void removeLines(String cartId, Collection<String> keys) {
        Map<String, CartLine> l = lines.get(cartId);
        if (l != null) keys.forEach(l::remove);
    }

    @Override
    public void saveMeta(String cartId, CartMeta meta) {
        metas.put(cartId, meta);
    }

    @Override
    public void delete(String cartId) {
        lines.remove(cartId);
        metas.remove(cartId);
    }

    @Override
    public int mergeInto(String guestCartId, String customerCartId, long customerId, int maxQtyPerLine) {
        CartData guest = load(guestCartId);
        if (!guest.exists()) return 0;
        CartMerger.Result r = CartMerger.merge(guest, load(customerCartId), customerId, maxQtyPerLine);
        r.lines().forEach(l -> saveLine(customerCartId, l));
        saveMeta(customerCartId, r.meta());
        delete(guestCartId);
        return guest.lines().size();
    }

    @Override
    public boolean markProcessed(String eventId) {
        return processed.add(eventId);
    }

    @Override
    public void unmarkProcessed(String eventId) {
        processed.remove(eventId);
    }
}
