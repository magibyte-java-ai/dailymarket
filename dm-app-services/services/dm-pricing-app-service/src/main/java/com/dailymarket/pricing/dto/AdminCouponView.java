package com.dailymarket.pricing.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import lombok.Builder;

/** admin.coupons.list item: api-spec Promo/Coupon plus admin fields. {@code used} = total live redemptions. */
@Builder
public record AdminCouponView(String code, String title, String label, String type, BigDecimal value, BigDecimal min,
                              BigDecimal maxDiscount, int maxUses, Integer maxUsesTotal, boolean firstOrderOnly,
                              LocalDate startsOn, LocalDate expiresAt, int used, boolean custom, boolean active,
                              String state, Map<String, TextDto> translations) {

    public record TextDto(String title, String label) {}
}
