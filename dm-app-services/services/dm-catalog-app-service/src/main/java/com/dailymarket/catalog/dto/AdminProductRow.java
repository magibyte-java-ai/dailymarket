package com.dailymarket.catalog.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.Builder;

/**
 * admin.products.list row (frontend AdminProductRow). {@code stock}: total units from dm-inventory-app-service (sum of
 * packs; for weighed products the best size); {@code onPromotion}: an automatic promotion from dm-pricing-app-service
 * covers it; {@code builtIn}: a demo catalogue product (can be edited, not deleted); {@code source}: demo | edited |
 * added (CSV-imported products count as added).
 */
@Builder
public record AdminProductRow(
        String id, String name, String category, String subcategory, String image, String emoji,
        BigDecimal price, BigDecimal priceMax, BigDecimal compareAt, int variants, int stock, boolean soldByWeight,
        String status, boolean isNew, boolean hasOptions, boolean hasPhoto, boolean onPromotion, boolean builtIn,
        String source, OffsetDateTime createdAt) {}