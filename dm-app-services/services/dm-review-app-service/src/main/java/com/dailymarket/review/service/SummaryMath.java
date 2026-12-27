package com.dailymarket.review.service;

import com.dailymarket.platform.events.ReviewEvents.ReviewSummaryChangedEvent;
import com.dailymarket.review.domain.ProductReviewSummary;
import com.dailymarket.review.dto.ReviewDtos.Summary;
import com.dailymarket.review.dto.ReviewDtos.SummaryView;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** Turns a product_review_summaries row (or none) into the API, internal and event shapes. */
public final class SummaryMath {

    private SummaryMath() {}

    public static ProductReviewSummary empty(Long productId) {
        return new ProductReviewSummary(productId, 0, null, 0, 0, 0, 0, 0, 0);
    }

    private static long n(Long v) {
        return v == null ? 0 : v;
    }

    /** dist keys "5" … "1" (always all five). */
    public static Map<String, Long> distribution(ProductReviewSummary s) {
        Map<String, Long> d = new LinkedHashMap<>();
        d.put("5", n(s.getFiveStarCount()));
        d.put("4", n(s.getFourStarCount()));
        d.put("3", n(s.getThreeStarCount()));
        d.put("2", n(s.getTwoStarCount()));
        d.put("1", n(s.getOneStarCount()));
        return d;
    }

    /** Average to one decimal for display (4.6); 0 when there are no reviews. */
    public static BigDecimal displayAverage(ProductReviewSummary s) {
        return s.getAverageRating() == null ? BigDecimal.ZERO : s.getAverageRating().setScale(1, RoundingMode.HALF_UP);
    }

    public static Summary toApi(ProductReviewSummary s) {
        return new Summary(displayAverage(s), n(s.getReviewCount()), distribution(s), n(s.getWithPhotosCount()));
    }

    public static SummaryView toInternal(ProductReviewSummary s) {
        Map<String, Integer> d = new LinkedHashMap<>();
        distribution(s).forEach((k, v) -> d.put(k, v.intValue()));
        return new SummaryView(s.getProductId(), n(s.getReviewCount()),
                s.getAverageRating() == null ? BigDecimal.ZERO.setScale(2) : s.getAverageRating(), d, (int) n(s.getWithPhotosCount()));
    }

    public static ReviewSummaryChangedEvent toEvent(ProductReviewSummary s, Instant at) {
        Map<Integer, Integer> d = new LinkedHashMap<>();
        distribution(s).forEach((k, v) -> d.put(Integer.parseInt(k), v.intValue()));
        return new ReviewSummaryChangedEvent(s.getProductId(), (int) n(s.getReviewCount()),
                s.getAverageRating() == null ? BigDecimal.ZERO.setScale(2) : s.getAverageRating(), d, (int) n(s.getWithPhotosCount()), at);
    }

    /** "John Daily" → "John D."; null → "Customer". */
    public static String authorName(String fullName) {
        if (fullName == null || fullName.isBlank()) return "Customer";
        String[] parts = fullName.trim().split("\\s+");
        return parts.length == 1 ? parts[0] : parts[0] + " " + Character.toUpperCase(parts[parts.length - 1].charAt(0)) + ".";
    }
}