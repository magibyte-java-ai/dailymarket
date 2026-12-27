package com.dailymarket.pricing.service;

import com.dailymarket.platform.error.ApiException;
import com.dailymarket.pricing.client.CatalogClient;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Product id ⇄ slug through dm-catalog-app-service. Reads degrade (unknown ids are shown as their number) and keep a small
 * in-process id → slug cache; writes (admin saves) fail with 503 if catalog is down, never guess.
 */
@Component
public class ProductLookup {

    private static final Logger log = LoggerFactory.getLogger(ProductLookup.class);
    private static final int MAX_CACHE = 10_000;

    private final CatalogClient catalog;
    private final Map<Long, String> slugCache = new ConcurrentHashMap<>();

    public ProductLookup(CatalogClient catalog) {
        this.catalog = catalog;
    }

    /** id → slug for display; falls back to the id as text. */
    public Map<Long, String> slugs(Collection<Long> ids) {
        Map<Long, String> out = new HashMap<>();
        Set<Long> missing = new LinkedHashSet<>();
        for (Long id : ids) {
            String s = slugCache.get(id);
            if (s != null) out.put(id, s);
            else missing.add(id);
        }
        if (!missing.isEmpty()) {
            try {
                for (CatalogClient.ProductRef p : catalog.byIds(missing)) {
                    if (p.productId() == null || p.slug() == null) continue;
                    out.put(p.productId(), p.slug());
                    if (slugCache.size() < MAX_CACHE) slugCache.put(p.productId(), p.slug());
                }
            } catch (RuntimeException e) {
                log.warn("catalog unavailable for product slugs: {}", e.getMessage());
            }
        }
        for (Long id : ids) out.putIfAbsent(id, String.valueOf(id));
        return out;
    }

    public List<String> slugList(Collection<Long> ids) {
        Map<Long, String> map = slugs(ids);
        List<String> out = new ArrayList<>();
        for (Long id : ids) out.add(map.get(id));
        return out;
    }

    /** slug → id; 400 for unknown slugs, 503 if catalog is down. Numeric values are taken as ids. */
    public Set<Long> ids(Collection<String> slugsOrIds) {
        Set<Long> out = new LinkedHashSet<>();
        List<String> slugs = new ArrayList<>();
        for (String s : slugsOrIds) {
            if (s == null || s.isBlank()) continue;
            if (s.chars().allMatch(Character::isDigit)) out.add(Long.parseLong(s));
            else slugs.add(s.trim());
        }
        if (slugs.isEmpty()) return out;
        List<CatalogClient.ProductRef> found;
        try {
            found = catalog.bySlugs(slugs);
        } catch (ApiException e) {
            throw e;
        } catch (RuntimeException e) {
            throw ApiException.unavailable("The product catalogue");
        }
        Map<String, Long> bySlug = new LinkedHashMap<>();
        for (CatalogClient.ProductRef p : found) bySlug.put(p.slug(), p.productId());
        List<String> unknown = slugs.stream().filter(s -> !bySlug.containsKey(s)).toList();
        if (!unknown.isEmpty()) {
            throw ApiException.validation("productIds", "Unknown products: " + String.join(", ", unknown));
        }
        for (String s : slugs) {
            Long id = bySlug.get(s);
            out.add(id);
            if (slugCache.size() < MAX_CACHE) slugCache.put(id, s);
        }
        return out;
    }
}
