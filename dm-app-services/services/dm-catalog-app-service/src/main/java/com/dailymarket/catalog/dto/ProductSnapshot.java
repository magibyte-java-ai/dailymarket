package com.dailymarket.catalog.dto;

import java.math.BigDecimal;
import java.util.List;
import lombok.Builder;

/** The internal contract other services depend on (CONVENTIONS §4). Names are in the caller's Accept-Language. */
@Builder
public record ProductSnapshot(
        Long productId, String slug, String name, String image, String categorySlug, String subcategorySlug,
        boolean soldByWeight, boolean active, List<Variant> variants, List<OptionGroup> optionGroups) {

    public record Variant(Long variantId, String code, String label, Integer grams, BigDecimal price,
                          BigDecimal compareAt, String sku, boolean pricePoint) {}

    public record OptionGroup(String code, String label, String type, List<Choice> choices) {}

    public record Choice(String code, String label, BigDecimal price) {}
}