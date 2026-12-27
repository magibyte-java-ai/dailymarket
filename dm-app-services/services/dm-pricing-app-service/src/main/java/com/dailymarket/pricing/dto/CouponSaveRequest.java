package com.dailymarket.pricing.dto;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/**
 * PUT /admin/coupons/:code (prototype coupon form). {@code type}: percent | fixed | shipping ({@code freeship} is
 * accepted as an alias). {@code maxUses} = uses per customer (1–99). {@code label} is the form's "description".
 * {@code isNew}: create only (409 CODE_TAKEN when the code exists; without it an unknown code is 404).
 * The rules of the form are checked in the service so every problem comes back in {@code fields}.
 * {@code maxUsesTotal}, {@code maxDiscount}, {@code firstOrderOnly}, {@code startsOn}, {@code active} and
 * {@code translations} are optional extensions; when absent the stored values are kept.
 */
public record CouponSaveRequest(
        @Size(max = 80) String title,
        @Size(max = 120) String label,
        String type,
        BigDecimal value,
        BigDecimal min,
        @Positive BigDecimal maxDiscount,
        Integer maxUses,
        @Positive Integer maxUsesTotal,
        Boolean firstOrderOnly,
        LocalDate startsOn,
        /** "2026-12-31" (last valid day, MYT); an ISO date-time is cut to its date */
        String expiresAt,
        Boolean active,
        Boolean isNew,
        Map<String, AdminCouponView.TextDto> translations) {}
