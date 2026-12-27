package com.dailymarket.catalog.dto;

/**
 * admin.products.list filters (besides page, pageSize, sort). {@code stock}: in | low | out (low = 1..lowThreshold
 * on the biggest size); {@code source}: demo | edited | added; {@code flag}: deal | new | nophoto | options | promo.
 */
public record AdminProductQuery(String q, String category, String subcategory, String status, String source, String flag,
                                String stock, Integer lowThreshold) {}