package com.dailymarket.pricing.service.quote;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * Pure coupon eligibility rules. {@code today} is the shop's local date (MYT): {@code expires_on} is the last valid
 * day, inclusive. Reasons: PROMO_NOT_FOUND, PROMO_NOT_STARTED, PROMO_EXPIRED, LOGIN_REQUIRED, PROMO_USED_UP, MIN_SPEND.
 */
public final class CouponRules {

    private CouponRules() {}

    public static final String NOT_FOUND = "PROMO_NOT_FOUND";
    public static final String NOT_STARTED = "PROMO_NOT_STARTED";
    public static final String EXPIRED = "PROMO_EXPIRED";
    public static final String LOGIN_REQUIRED = "LOGIN_REQUIRED";
    public static final String USED_UP = "PROMO_USED_UP";
    public static final String MIN_SPEND = "PROMO_MIN_SPEND";
    public static final String INACTIVE = "PROMO_INACTIVE";

    public record Facts(String code, boolean active, LocalDate startsOn, LocalDate expiresOn, BigDecimal minSpend,
                        int maxUsesPerCustomer, Integer maxUsesTotal, boolean firstOrderOnly) {}

    public record Usage(int usedByCustomer, int usedTotal) {
        public static final Usage NONE = new Usage(0, 0);
    }

    public record Check(boolean valid, String reason, String message) {
        static Check ok(String message) {
            return new Check(true, null, message);
        }

        static Check fail(String reason, String message) {
            return new Check(false, reason, message);
        }
    }

    /**
     * @param coupon     null when the code doesn't exist
     * @param customerId null for guests (per-customer usage is then checked at checkout)
     * @param subtotal   basket subtotal for the minimum-spend rule; null skips that rule
     */
    public static Check check(String requestedCode, Facts coupon, Usage usage, Long customerId, BigDecimal subtotal, LocalDate today) {
        if (coupon == null) {
            return Check.fail(NOT_FOUND, "That promo code is not valid.");
        }
        String code = coupon.code();
        if (!coupon.active()) {
            return Check.fail(INACTIVE, code + " is not available right now.");
        }
        if (coupon.startsOn() != null && today.isBefore(coupon.startsOn())) {
            return Check.fail(NOT_STARTED, code + " starts on " + coupon.startsOn() + ".");
        }
        if (today.isAfter(coupon.expiresOn())) {
            return Check.fail(EXPIRED, code + " expired on " + coupon.expiresOn() + ".");
        }
        Usage u = usage == null ? Usage.NONE : usage;
        // maxUsesTotal = limit across all customers; maxUsesPerCustomer = this shopper's limit
        if (coupon.maxUsesTotal() != null && u.usedTotal() >= coupon.maxUsesTotal()) {
            return Check.fail(USED_UP, code + " has been fully redeemed — no uses left.");
        }
        if (customerId != null && u.usedByCustomer() >= coupon.maxUsesPerCustomer()) {
            return Check.fail(USED_UP, "You have used " + code + " " + u.usedByCustomer() + "/" + coupon.maxUsesPerCustomer()
                    + " times — no uses left.");
        }
        if (coupon.firstOrderOnly() && customerId == null) {
            return Check.fail(LOGIN_REQUIRED, "Log in to use " + code + ".");
        }
        BigDecimal min = coupon.minSpend() == null ? BigDecimal.ZERO : coupon.minSpend();
        if (subtotal != null && subtotal.compareTo(min) < 0) {
            BigDecimal more = min.subtract(subtotal).setScale(2, RoundingMode.HALF_UP);
            return Check.fail(MIN_SPEND, "Add RM" + more.toPlainString() + " more to use " + code + ".");
        }
        int nextUse = customerId == null ? 1 : u.usedByCustomer() + 1;
        return Check.ok(code + " applied. Use " + nextUse + " of " + coupon.maxUsesPerCustomer() + ".");
    }

    /** Uses left for this customer (guests: all of them). */
    public static int remaining(Facts coupon, Usage usage) {
        int used = usage == null ? 0 : usage.usedByCustomer();
        return Math.max(0, coupon.maxUsesPerCustomer() - used);
    }
}
