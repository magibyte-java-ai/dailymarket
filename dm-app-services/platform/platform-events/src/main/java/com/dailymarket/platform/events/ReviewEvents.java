package com.dailymarket.platform.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

/** Published by dm-review-app-service. Keyed by product id. */
public final class ReviewEvents {
    private ReviewEvents() {}

    /** review.changed. change: created, updated, deleted, replied, hidden. */
    public record ReviewChangedEvent(Long reviewId, Long productId, Long customerId, String change, Instant occurredAt) {}

    /** summary.changed: the product's rating summary (catalog keeps a display copy). */
    public record ReviewSummaryChangedEvent(
            Long productId, int reviewCount, BigDecimal averageRating, Map<Integer, Integer> distribution,
            int withMedia, Instant occurredAt) {}
}
