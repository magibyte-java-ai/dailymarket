package com.dailymarket.catalog.dto;

import java.util.List;

/**
 * Storefront listing filters (REST query parameters and the GraphQL ProductFilter input).
 * {@code ids}: only these slugs (kept in this order when no sort is given); {@code exclude}: leave this slug out.
 */
public record ProductFilter(String category, String subcategory, String tag, String sort, Boolean inStock, Boolean deals,
                            List<String> ids, String exclude) {

    public ProductFilter(String category, String subcategory, String tag, String sort, Boolean inStock, Boolean deals) {
        this(category, subcategory, tag, sort, inStock, deals, null, null);
    }

    public static ProductFilter none() {
        return new ProductFilter(null, null, null, null, null, null, null, null);
    }
}