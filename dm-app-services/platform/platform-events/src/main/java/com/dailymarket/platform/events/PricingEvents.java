package com.dailymarket.platform.events;

import java.time.Instant;

/** Published by dm-pricing-app-service. */
public final class PricingEvents {
    private PricingEvents() {}

    /** promotion.changed */
    public record PromotionChangedEvent(Long promotionId, String slug, boolean deleted, Instant occurredAt) {}

    /** coupon.changed */
    public record CouponChangedEvent(Long couponId, String code, boolean deleted, Instant occurredAt) {}
}
