package com.dailymarket.platform.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/**
 * The success envelope of every REST endpoint: {@code { "data": ..., "meta": { page, pageSize, total } }}.
 * {@code meta} is present only on paged lists. Errors are RFC 7807 problem details instead
 * (see {@link com.dailymarket.platform.error.GlobalExceptionHandler}).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(T data, PageMeta meta) {

    public static <T> ApiResponse<T> of(T data) {
        return new ApiResponse<>(data, null);
    }

    public static <T> ApiResponse<List<T>> page(Page<T> page) {
        return new ApiResponse<>(page.getContent(), PageMeta.of(page));
    }

    public static <E, T> ApiResponse<List<T>> page(Page<E> page, Function<E, T> mapper) {
        return new ApiResponse<>(page.getContent().stream().map(mapper).toList(), PageMeta.of(page));
    }

    public static <T> ApiResponse<List<T>> list(List<T> items, int page, int pageSize, long total) {
        return new ApiResponse<>(items, new PageMeta(page, pageSize, total));
    }

    /** 1-based page number, as the API uses. */
    public record PageMeta(int page, int pageSize, long total) {
        public static PageMeta of(Page<?> page) {
            return new PageMeta(page.getNumber() + 1, page.getSize(), page.getTotalElements());
        }
    }
}
