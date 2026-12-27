package com.dailymarket.catalog.dto;

import java.math.BigDecimal;
import java.util.Map;
import lombok.Builder;

/**
 * A product's scalar data in the caller's language, assembled in a few batch queries. It backs the REST summaries
 * and detail, the internal snapshots and the GraphQL {@code Product} type (nested fields are resolved with
 * {@code @BatchMapping}). {@code pk} is the database id and is never exposed publicly; {@code id} is the slug.
 */
@Builder(toBuilder = true)
public record ProductNode(
        Long pk, String id, String name, String description, String nutrition, String served, String storage,
        String emoji, String tint, Map<String, Object> specs,
        Long categoryId, Long subcategoryId, String category, String subcategory, String vendorId, String image,
        BigDecimal price, BigDecimal compareAt, String unitLabel, BigDecimal pricePer100g,
        boolean inStock, boolean isNew, boolean onSale, boolean hasOptions, boolean soldByWeight,
        Integer weightStepGrams, Integer maxWeightOptions, String status) {

    public String slug() {
        return id;
    }
}
