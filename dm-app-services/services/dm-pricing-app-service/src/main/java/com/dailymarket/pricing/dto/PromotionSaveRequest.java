package com.dailymarket.pricing.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * PUT /admin/promotions/:id ({@code new} creates). Body (frontend PromotionInput):
 * {@code {name, type: percent|bxgy|threshold, category, productIds, value, min, buy, get, startsAt, endsAt, active}}.
 * {@code value} is the percent (percent) or RM amount (threshold). {@code startsAt}/{@code endsAt}: a date
 * ("2026-11-23", endsAt inclusive, MYT), an ISO date-time, or blank/absent = open-ended. {@code category} is a catalog
 * category slug ("" = none); {@code productIds} are product slugs. The form rules are checked in the service so all
 * problems come back in {@code fields}. JSON "buy"/"get" bind to buyQty/freeQty (a record accessor named get() breaks
 * Hibernate Validator's traversable resolver). Extensions: badge (default derived from the type), priority, translations.
 */
public record PromotionSaveRequest(
        @Size(max = 120) String name,
        @Size(max = 40) String badge,
        String type,
        String category,
        List<String> productIds,
        BigDecimal value,
        BigDecimal min,
        @JsonProperty("buy") Integer buyQty,
        @JsonProperty("get") Integer freeQty,
        Integer priority,
        String startsAt,
        String endsAt,
        Boolean active,
        Map<String, AdminPromotionView.TextDto> translations) {}
