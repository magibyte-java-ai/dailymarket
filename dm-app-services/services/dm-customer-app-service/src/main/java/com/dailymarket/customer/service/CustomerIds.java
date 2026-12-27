package com.dailymarket.customer.service;

import com.dailymarket.platform.error.ApiException;

/**
 * Customer ids in the API look like {@code usr_1001} (api-spec). customer_profiles has no public_id column, so the
 * external id is the identity user id with a prefix; plain numbers are accepted too (links from other services).
 */
public final class CustomerIds {
    private CustomerIds() {}

    public static final String PREFIX = "usr_";

    public static String format(Long id) {
        return id == null ? null : PREFIX + id;
    }

    public static Long parse(String external) {
        if (external == null) throw ApiException.notFound("customer", null);
        String s = external.startsWith(PREFIX) ? external.substring(PREFIX.length()) : external;
        try {
            long v = Long.parseLong(s);
            if (v <= 0) throw ApiException.notFound("customer", external);
            return v;
        } catch (NumberFormatException e) {
            throw ApiException.notFound("customer", external);
        }
    }
}
