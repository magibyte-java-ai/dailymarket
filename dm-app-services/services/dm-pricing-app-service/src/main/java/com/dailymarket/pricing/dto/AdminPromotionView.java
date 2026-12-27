package com.dailymarket.pricing.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * admin.promotions.list item (frontend PromotionAdmin). {@code category} is the category slug or "" (none);
 * {@code startsAt}/{@code endsAt} are MYT dates "YYYY-MM-DD" (endsAt = last day, inclusive) or "" when open-ended.
 * {@code value}: % off (percent) or RM saved (threshold), 0 for bxgy. {@code min}, {@code buy}, {@code get} always set
 * (0 / 1 / 1 when not used by the type). {@code state}: live | scheduled | ended | off.
 * Extensions: badge, priority, translations.
 */
@Builder
public record AdminPromotionView(String id, String name, String type, String category, List<String> productIds,
                                 BigDecimal value, BigDecimal min, int buy, int get, String startsAt, String endsAt,
                                 boolean active, String state, String badge, int priority,
                                 Map<String, TextDto> translations) {

    public record TextDto(String name, String badge) {}
}
