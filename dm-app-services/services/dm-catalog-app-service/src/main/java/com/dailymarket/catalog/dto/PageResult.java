package com.dailymarket.catalog.dto;

import java.util.List;
import java.util.function.Function;

/** A page of results with 1-based page numbers. */
public record PageResult<T>(List<T> items, int page, int pageSize, long total) {
    public <R> PageResult<R> map(Function<T, R> f) {
        return new PageResult<>(items.stream().map(f).toList(), page, pageSize, total);
    }
}