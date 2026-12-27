package com.dailymarket.delivery.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.LocalDate;

/** POST /internal/delivery/fee (CONVENTIONS §4). */
public record FeeRequest(
        Long customerId,
        @Pattern(regexp = "^[0-9]{5}$", message = "Postcode should be 5 digits") String postcode,
        @NotBlank String method,
        @PositiveOrZero BigDecimal subtotal,
        LocalDate date,
        String slotCode,
        String pickupStoreCode) {}