package com.dailymarket.pricing.dto;

import jakarta.validation.constraints.NotBlank;
import java.math.BigDecimal;

/** POST /internal/coupons/validate. */
public record CouponValidateRequest(@NotBlank String code, Long customerId, BigDecimal subtotal) {}
