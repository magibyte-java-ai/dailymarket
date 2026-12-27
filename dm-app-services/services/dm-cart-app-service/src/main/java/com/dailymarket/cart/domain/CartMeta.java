package com.dailymarket.cart.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/** Field {@code meta} of {@code cart:{cartId}}: owner, coupon, substitution default, rewards toggles, guest postcode. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CartMeta(Long customerId, String couponCode, String subDefault, Boolean usePoints, Boolean useWallet,
                       String postcode, Instant updatedAt) {

    public static final CartMeta EMPTY = new CartMeta(null, null, null, null, null, null, null);

    public String substitutionDefault() {
        return subDefault == null ? "similar" : subDefault;
    }

    public boolean points() {
        return Boolean.TRUE.equals(usePoints);
    }

    public boolean wallet() {
        return Boolean.TRUE.equals(useWallet);
    }

    public CartMeta withCustomer(Long id) {
        return new CartMeta(id, couponCode, subDefault, usePoints, useWallet, postcode, Instant.now());
    }

    public CartMeta withCoupon(String code) {
        return new CartMeta(customerId, code, subDefault, usePoints, useWallet, postcode, Instant.now());
    }

    public CartMeta withSubDefault(String s) {
        return new CartMeta(customerId, couponCode, s, usePoints, useWallet, postcode, Instant.now());
    }

    public CartMeta withRewards(Boolean points, Boolean wallet) {
        return new CartMeta(customerId, couponCode, subDefault, points, wallet, postcode, Instant.now());
    }

    public CartMeta withPostcode(String p) {
        return new CartMeta(customerId, couponCode, subDefault, usePoints, useWallet, p, Instant.now());
    }
}
