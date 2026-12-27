package com.dailymarket.cart.client;

import com.dailymarket.cart.client.ClientModels.ProductSnapshot;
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

/** dm-catalog-app-service: POST /internal/products/snapshot (names in the caller's Accept-Language). */
@Component
public class CatalogClient {

    private static final ParameterizedTypeReference<ApiResponse<List<ProductSnapshot>>> TYPE = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public CatalogClient(ServiceClients clients) {
        this.http = clients.forService("catalog");
    }

    @CircuitBreaker(name = "catalog")
    @Retry(name = "catalog")
    public List<ProductSnapshot> snapshot(Collection<String> slugs) {
        ApiResponse<List<ProductSnapshot>> res = http.post().uri("/internal/products/snapshot")
                .body(Map.of("slugs", slugs)).retrieve().body(TYPE);
        return res == null || res.data() == null ? List.of() : res.data();
    }
}
