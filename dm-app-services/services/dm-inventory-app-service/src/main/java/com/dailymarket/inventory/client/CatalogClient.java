package com.dailymarket.inventory.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** dm-catalog-app-service internal API (CONVENTIONS §4): product slug ⇄ id, names, variants. */
@Component
public class CatalogClient {

    private static final ParameterizedTypeReference<ApiResponse<List<Product>>> LIST = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public CatalogClient(ServiceClients clients) {
        this.http = clients.forService("catalog");
    }

    /** The ProductSnapshot fields inventory uses. */
    public record Product(Long productId, String slug, String name, Boolean soldByWeight, Boolean active, List<Variant> variants,
                          String image, String categorySlug) {

        public Product(Long productId, String slug, String name, Boolean soldByWeight, Boolean active, List<Variant> variants) {
            this(productId, slug, name, soldByWeight, active, variants, null, null);
        }

        public boolean weighed() {
            return Boolean.TRUE.equals(soldByWeight);
        }
    }

    public record Variant(Long variantId, String code, String label, Integer grams) {}

    @CircuitBreaker(name = "catalog")
    @Retry(name = "catalog")
    public List<Product> bySlugs(Collection<String> slugs) {
        ApiResponse<List<Product>> res = http.post().uri("/internal/products/snapshot").body(Map.of("slugs", slugs)).retrieve().body(LIST);
        return res == null || res.data() == null ? List.of() : res.data();
    }

    @CircuitBreaker(name = "catalog")
    @Retry(name = "catalog")
    public List<Product> byIds(Collection<Long> ids) {
        ApiResponse<List<Product>> res = http.post().uri("/internal/products/by-ids").body(Map.of("ids", ids)).retrieve().body(LIST);
        return res == null || res.data() == null ? List.of() : res.data();
    }
}
