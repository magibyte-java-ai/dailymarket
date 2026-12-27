package com.dailymarket.pricing.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.util.List;
import lombok.Builder;

/**
 * GET /promotions/automatic item (frontend AutoPromotion). {@code id} is the promotion slug; {@code productIds} are
 * product slugs; {@code categories} lists the category slug (0 or 1). {@code value}: % off or RM saved (0 for bxgy).
 * {@code startsAt}/{@code endsAt}: ISO date-times, absent when open-ended.
 */
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AutomaticPromotionView(String id, String name, String type, String category, List<String> categories,
                                     List<String> productIds, BigDecimal value, BigDecimal min, Integer buy, Integer get,
                                     String startsAt, String endsAt, String badge) {}
