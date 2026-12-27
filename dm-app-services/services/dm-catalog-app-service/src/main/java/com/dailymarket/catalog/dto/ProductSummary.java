package com.dailymarket.catalog.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import lombok.Builder;

/**
 * Listing card (catalog.products, catalog.search; frontend ProductSummary). id is the product slug.
 * {@code inStock} comes from dm-inventory-app-service (any size with stock).
 */
@Builder(toBuilder = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProductSummary(
        String id, String name, String category, String subcategory, String image, String emoji, String tint,
        BigDecimal price, BigDecimal compareAt, String unitLabel, BigDecimal pricePer100g,
        boolean inStock, boolean isNew, BigDecimal rating, int reviewCount, boolean hasOptions) {}