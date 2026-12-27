package com.dailymarket.pricing.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * {@code { valid, code, title, label, type, value, reason }} (CONVENTIONS §4), plus the fields dm-cart-app-service needs to
 * show the Promo: {@code message, min, maxUses, used, remaining, expiresAt}.
 */
public record CouponValidation(
        boolean valid, String code, String title, String label, String type, BigDecimal value, String reason,
        String message, BigDecimal min, Integer maxUses, Integer used, Integer remaining, LocalDate expiresAt) {}
