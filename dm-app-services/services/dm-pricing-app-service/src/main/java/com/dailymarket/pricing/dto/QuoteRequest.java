package com.dailymarket.pricing.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.util.List;

/**
 * POST /internal/quotes (CONVENTIONS §4). Extensions (optional, ignored by callers that don't send them):
 * {@code orderId} (needed to store a quote_snapshot, whose order_id is NOT NULL) and, per line, {@code categoryId}
 * and {@code taxClass} (otherwise derived from {@code categorySlug} via dm.pricing.categories).
 * <p>{@code shipping} null = no delivery method chosen yet (the response's shipping is then null). {@code freeOver}
 * (optional): the method's free-delivery threshold; when sent, {@code shipping} is the base fee and pricing applies
 * "free when subtotal − coupon discount ≥ freeOver" itself (dm-cart-app-service sends it; callers that send a final fee omit it).
 */
public record QuoteRequest(
        Long customerId,
        String couponCode,
        @PositiveOrZero BigDecimal shipping,
        @PositiveOrZero Integer pointsUsed,
        @PositiveOrZero BigDecimal pointsAmount,
        @PositiveOrZero BigDecimal walletAmount,
        Boolean persist,
        Long orderId,
        @NotNull @Valid List<Line> lines,
        @PositiveOrZero BigDecimal freeOver) {

    public QuoteRequest(Long customerId, String couponCode, BigDecimal shipping, Integer pointsUsed, BigDecimal pointsAmount,
                        BigDecimal walletAmount, Boolean persist, Long orderId, List<Line> lines) {
        this(customerId, couponCode, shipping, pointsUsed, pointsAmount, walletAmount, persist, orderId, lines, null);
    }

    public record Line(
            Long productId,
            String productSlug,
            String categorySlug,
            Long categoryId,
            String taxClass,
            Long variantId,
            @NotNull @PositiveOrZero Integer quantity,
            @PositiveOrZero BigDecimal unitPrice,
            @PositiveOrZero BigDecimal optionsPrice,
            @PositiveOrZero BigDecimal lineTotal) {}
}
