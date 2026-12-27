package com.dailymarket.review.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dailymarket.review.domain.ProductReviewSummary;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SummaryMathTest {

    private final ProductReviewSummary s = new ProductReviewSummary(1L, 12, new BigDecimal("4.58"), 8, 3, 1, 0, 0, 2);

    @Test
    void apiShapeRoundsAverageAndListsAllStars() {
        var api = SummaryMath.toApi(s);
        assertThat(api.count()).isEqualTo(12);
        assertThat(api.average()).isEqualByComparingTo("4.6");
        assertThat(api.distribution()).containsExactly(
                java.util.Map.entry("5", 8L), java.util.Map.entry("4", 3L), java.util.Map.entry("3", 1L),
                java.util.Map.entry("2", 0L), java.util.Map.entry("1", 0L));
        assertThat(api.withPhotos()).isEqualTo(2);
    }

    @Test
    void emptyProductHasZeroSummary() {
        var internal = SummaryMath.toInternal(SummaryMath.empty(9L));
        assertThat(internal.reviewCount()).isZero();
        assertThat(internal.averageRating()).isEqualByComparingTo("0");
        assertThat(internal.distribution()).hasSize(5).allSatisfy((k, v) -> assertThat(v).isZero());
    }

    @Test
    void eventCarriesTheExactAverage() {
        var e = SummaryMath.toEvent(s, Instant.EPOCH);
        assertThat(e.averageRating()).isEqualByComparingTo("4.58");
        assertThat(e.distribution().get(5)).isEqualTo(8);
        assertThat(e.reviewCount()).isEqualTo(12);
    }

    @Test
    void authorNames() {
        assertThat(SummaryMath.authorName("John Daily")).isEqualTo("John D.");
        assertThat(SummaryMath.authorName("Mei Ling tan")).isEqualTo("Mei T.");
        assertThat(SummaryMath.authorName("Aina")).isEqualTo("Aina");
        assertThat(SummaryMath.authorName(null)).isEqualTo("Customer");
    }
}