package com.dailymarket.inventory.service;

import com.dailymarket.inventory.client.CatalogClient;
import com.dailymarket.inventory.client.CatalogClient.Product;
import com.dailymarket.platform.error.ApiException;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Product lookups through dm-catalog-app-service. {@link #requireBySlug} is for writes (404 unknown, 503 when catalog is
 * down); {@link #byIdsOrEmpty} degrades to "no names" for reads and background jobs.
 */
@Component
public class ProductCatalog {

    private static final Logger log = LoggerFactory.getLogger(ProductCatalog.class);

    private final CatalogClient catalog;

    public ProductCatalog(CatalogClient catalog) {
        this.catalog = catalog;
    }

    /** A slug (the API's product id). A purely numeric value is taken as the catalog id, resolved best-effort. */
    public Product requireBySlug(String slug) {
        if (slug != null && !slug.isEmpty() && slug.chars().allMatch(Character::isDigit)) {
            long id = Long.parseLong(slug);
            return byIdOrEmpty(id).orElse(new Product(id, slug, null, null, null, List.of()));
        }
        List<Product> found;
        try {
            found = catalog.bySlugs(List.of(slug));
        } catch (ApiException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("catalog unavailable: {}", e.getMessage());
            throw ApiException.unavailable("The product catalogue");
        }
        return found.stream().filter(p -> slug.equals(p.slug())).findFirst()
                .or(() -> found.stream().findFirst())
                .orElseThrow(() -> ApiException.notFound("product", slug));
    }

    public Map<Long, Product> byIdsOrEmpty(Collection<Long> ids) {
        Map<Long, Product> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        try {
            for (Product p : catalog.byIds(ids)) if (p.productId() != null) out.put(p.productId(), p);
        } catch (RuntimeException e) {
            log.warn("catalog unavailable, continuing without product names: {}", e.getMessage());
        }
        return out;
    }

    public Optional<Product> byIdOrEmpty(long id) {
        return Optional.ofNullable(byIdsOrEmpty(List.of(id)).get(id));
    }
}
