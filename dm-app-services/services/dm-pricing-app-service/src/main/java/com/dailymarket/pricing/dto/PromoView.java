package com.dailymarket.pricing.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** api-spec Promo: a promo code as the shopper sees it. state: active | used-up | expired. */
public record PromoView(String code, String title, String label, String type, BigDecimal value, BigDecimal min,
                        int maxUses, int used, int remaining, LocalDate expiresAt, String state) {}
