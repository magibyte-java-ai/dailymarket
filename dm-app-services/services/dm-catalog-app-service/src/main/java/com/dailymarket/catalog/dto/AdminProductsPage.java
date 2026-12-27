package com.dailymarket.catalog.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * admin.products.list envelope: like ApiResponse.page, plus the counts the products table shows
 * ({@code filtered}, {@code all}, {@code added}) and the low-stock threshold used for {@code stock=low}.
 */
public record AdminProductsPage<T>(List<T> data, Meta meta) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Meta(int page, int pageSize, long total, Long filtered, Long all, Long added, Integer lowThreshold) {}
}