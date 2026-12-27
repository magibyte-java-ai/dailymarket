package com.dailymarket.review.client;

import com.dailymarket.platform.error.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Product slug ⇄ id with a small in-memory TTL cache in front of the catalog client (slugs rarely change).
 * Slug → id is required (catalog down → 503); id → slug/name degrades to the numeric id.
 */
@Component
public class ProductResolver {

    private static final Logger log = LoggerFactory.getLogger(ProductResolver.class);

    private record Entry(CatalogClient.ProductRef ref, Instant expires) {}

    private final CatalogClient catalog;
    private final Duration ttl;
    private final Clock clock;
    private final Map<String, Entry> bySlug = new ConcurrentHashMap<>();
    private final Map<Long, Entry> byId = new ConcurrentHashMap<>();

    public ProductResolver(CatalogClient catalog, @Value("${dm.review.product-cache-ttl:10m}") Duration ttl, Clock clock) {
        this.catalog = catalog;
        this.ttl = ttl;
        this.clock = clock;
    }

    /** 404 for an unknown product; 503 problem when catalog is unavailable. */
    public CatalogClient.ProductRef bySlug(String slug) {
        Entry e = bySlug.get(slug);
        if (e != null && e.expires().isAfter(clock.instant())) return e.ref();
        CatalogClient.ProductRef ref = catalog.bySlugs(List.of(slug)).stream()
                .filter(p -> slug.equalsIgnoreCase(p.slug())).findFirst()
                .orElseThrow(() -> ApiException.notFound("Product", slug));
        put(ref);
        return ref;
    }

    /** Best effort: missing entries mean catalog didn't answer (callers fall back to the numeric id). */
    public Map<Long, CatalogClient.ProductRef> byIds(Collection<Long> ids) {
        Map<Long, CatalogClient.ProductRef> out = new HashMap<>();
        List<Long> missing = new ArrayList<>();
        Instant now = clock.instant();
        for (Long id : ids) {
            Entry e = byId.get(id);
            if (e != null && e.expires().isAfter(now)) out.put(id, e.ref());
            else missing.add(id);
        }
        if (!missing.isEmpty()) {
            try {
                for (CatalogClient.ProductRef ref : catalog.byIds(missing)) {
                    put(ref);
                    out.put(ref.productId(), ref);
                }
            } catch (RuntimeException ex) {
                log.warn("catalog unavailable for product names: {}", ex.getMessage());
            }
        }
        return out;
    }

    private void put(CatalogClient.ProductRef ref) {
        Entry e = new Entry(ref, clock.instant().plus(ttl));
        if (ref.slug() != null) bySlug.put(ref.slug(), e);
        if (ref.productId() != null) byId.put(ref.productId(), e);
    }
}