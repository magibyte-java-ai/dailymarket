package com.dailymarket.review.client;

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

/** dm-catalog-app-service POST /internal/products/snapshot and /by-ids (CONVENTIONS §4). Only the fields we need are read. */
@Component
public class CatalogClient {

    private static final ParameterizedTypeReference<ApiResponse<List<ProductRef>>> TYPE = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public CatalogClient(ServiceClients clients) {
        this.http = clients.forService("catalog");
    }

    @CircuitBreaker(name = "catalog")
    @Retry(name = "catalog")
    public List<ProductRef> bySlugs(Collection<String> slugs) {
        ApiResponse<List<ProductRef>> res = http.post().uri("/internal/products/snapshot").body(Map.of("slugs", slugs)).retrieve().body(TYPE);
        return res == null || res.data() == null ? List.of() : res.data();
    }

    @CircuitBreaker(name = "catalog")
    @Retry(name = "catalog")
    public List<ProductRef> byIds(Collection<Long> ids) {
        ApiResponse<List<ProductRef>> res = http.post().uri("/internal/products/by-ids").body(Map.of("ids", ids)).retrieve().body(TYPE);
        return res == null || res.data() == null ? List.of() : res.data();
    }

    /** The ProductSnapshot fields dm-review-app-service reads (image: Admin › Reviews thumbnail). */
    public record ProductRef(Long productId, String slug, String name, String image, Boolean active) {}
}