package com.dailymarket.cart.domain;

import java.util.Comparator;
import java.util.List;

/** A cart as stored: meta plus lines (in the order they were added). */
public record CartData(String id, CartMeta meta, List<CartLine> lines, boolean exists) {

    public CartData {
        meta = meta == null ? CartMeta.EMPTY : meta;
        lines = lines == null ? List.of() : lines.stream()
                .sorted(Comparator.comparing((CartLine l) -> l.addedAt() == null ? java.time.Instant.EPOCH : l.addedAt())
                        .thenComparing(CartLine::key))
                .toList();
    }

    public static CartData empty(String id) {
        return new CartData(id, CartMeta.EMPTY, List.of(), false);
    }

    public CartLine line(String key) {
        return lines.stream().filter(l -> l.key().equals(key)).findFirst().orElse(null);
    }
}
