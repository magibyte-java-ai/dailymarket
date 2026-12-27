package com.dailymarket.platform.web;

import com.dailymarket.platform.error.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Paging and sorting query parameters for admin tables: {@code ?page=1&pageSize=20&sort=createdAt,desc;total,asc}.
 * Bind with {@code @ModelAttribute PageQuery q} (or as a plain controller parameter).
 *
 * <p>Sort fields are whitelisted per endpoint: the map translates API field names to entity property paths,
 * so clients can never sort on an unindexed or private column.
 */
public record PageQuery(Integer page, Integer pageSize, String sort) {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    public int pageOrDefault() {
        return page == null || page < 1 ? 1 : page;
    }

    public int pageSizeOrDefault() {
        if (pageSize == null || pageSize < 1) return DEFAULT_PAGE_SIZE;
        return Math.min(pageSize, MAX_PAGE_SIZE);
    }

    public Pageable toPageable(Map<String, String> sortable, Sort defaultSort) {
        return PageRequest.of(pageOrDefault() - 1, pageSizeOrDefault(), toSort(sortable, defaultSort));
    }

    public Pageable toPageable(Sort defaultSort) {
        return PageRequest.of(pageOrDefault() - 1, pageSizeOrDefault(), defaultSort);
    }

    public Sort toSort(Map<String, String> sortable, Sort defaultSort) {
        if (sort == null || sort.isBlank()) return defaultSort;
        List<Sort.Order> orders = new ArrayList<>();
        for (String part : sort.split(";")) {
            String[] bits = part.trim().split(",");
            String property = sortable.get(bits[0].trim());
            if (property == null) {
                throw ApiException.validation("sort", "Sort by one of: " + String.join(", ", sortable.keySet()));
            }
            boolean desc = bits.length > 1 && bits[1].trim().equalsIgnoreCase("desc");
            orders.add(desc ? Sort.Order.desc(property) : Sort.Order.asc(property));
        }
        return Sort.by(orders);
    }

    /** Offset for hand-written SQL. */
    public long offset() {
        return (long) (pageOrDefault() - 1) * pageSizeOrDefault();
    }
}
