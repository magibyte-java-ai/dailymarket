package com.dailymarket.catalog.dto;

import java.math.BigDecimal;
import java.util.Map;

/** dm-review-app-service POST /internal/reviews/summaries item. */
public record ReviewSummary(Long productId, int reviewCount, BigDecimal averageRating, Map<String, Integer> distribution, int withMedia) {
    public static ReviewSummary empty(Long productId) {
        return new ReviewSummary(productId, 0, null, Map.of("5", 0, "4", 0, "3", 0, "2", 0, "1", 0), 0);
    }
}