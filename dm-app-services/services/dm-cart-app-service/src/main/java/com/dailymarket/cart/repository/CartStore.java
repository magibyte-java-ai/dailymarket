package com.dailymarket.cart.repository;

import com.dailymarket.cart.domain.CartData;
import com.dailymarket.cart.domain.CartLine;
import com.dailymarket.cart.domain.CartMeta;
import java.util.Collection;

/** Cart persistence (Redis hash {@code cart:{cartId}}). Every write refreshes the cart's TTL. */
public interface CartStore {

    CartData load(String cartId);

    void saveLine(String cartId, CartLine line);

    void removeLines(String cartId, Collection<String> keys);

    void saveMeta(String cartId, CartMeta meta);

    void delete(String cartId);

    /**
     * Merges the guest cart into the customer cart once and deletes the guest cart (rules: {@link CartMerger};
     * Redis Cluster-safe steps: RedisCartStore#mergeInto).
     * @return the number of guest lines merged (0 if the guest cart didn't exist)
     */
    int mergeInto(String guestCartId, String customerCartId, long customerId, int maxQtyPerLine);

    /** SET NX with TTL: true the first time this event id is seen. */
    boolean markProcessed(String eventId);

    void unmarkProcessed(String eventId);
}
