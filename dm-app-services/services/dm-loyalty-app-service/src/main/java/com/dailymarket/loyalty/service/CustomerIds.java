package com.dailymarket.loyalty.service;

import com.dailymarket.platform.error.ApiException;

/** Admin URLs use the dm-customer-app-service id format {@code usr_<id>}; plain numbers are accepted too. */
public final class CustomerIds {
    private CustomerIds() {}

    public static String format(Long id) {
        return "usr_" + id;
    }

    public static Long parse(String external) {
        String s = external != null && external.startsWith("usr_") ? external.substring(4) : external;
        try {
            long v = Long.parseLong(s);
            if (v > 0) return v;
        } catch (NumberFormatException | NullPointerException ignored) {
            // fall through
        }
        throw ApiException.notFound("customer", external);
    }
}
