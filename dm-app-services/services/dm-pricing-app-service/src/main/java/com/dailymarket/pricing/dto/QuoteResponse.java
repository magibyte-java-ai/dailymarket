package com.dailymarket.pricing.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.Builder;

/** Response of POST /internal/quotes (CONVENTIONS §4), plus {@code shippingSaved} and {@code couponReason}. */
@Builder
@JsonInclude(JsonInclude.Include.ALWAYS)
public record QuoteResponse(
        UUID quoteId,
        BigDecimal subtotal,
        BigDecimal discount,
        List<PromotionAmount> promotions,
        BigDecimal promoTotal,
        BigDecimal shipping,
        BigDecimal shippingSaved,
        BigDecimal sst,
        BigDecimal taxRate,
        int pointsUsed,
        BigDecimal pointsAmount,
        BigDecimal walletAmount,
        BigDecimal total,
        String couponCode,
        /** the coupon gave a discount or free delivery */
        Boolean couponApplied,
        Boolean couponValid,
        String couponMessage,
        String couponReason) {

    public record PromotionAmount(String id, String name, BigDecimal amount) {}
}
