package com.dailymarket.order.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** dm-catalog-app-service adapter: product snapshots by slug (checkout) and by id (reorder). */
@Component
public class CatalogClient {

    private static final ParameterizedTypeReference<ApiResponse<List<ProductSnapshot>>> SNAPSHOTS = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public CatalogClient(ServiceClients clients) {
        this.http = clients.forService("catalog");
    }

    @CircuitBreaker(name = "catalog")
    @Retry(name = "catalog", fallbackMethod = "failed")
    public List<ProductSnapshot> snapshot(Collection<String> slugs) {
        return Downstream.data(http.post().uri("/internal/products/snapshot")
                .body(Map.of("slugs", List.copyOf(slugs))).retrieve().body(SNAPSHOTS), "Catalog");
    }

    @CircuitBreaker(name = "catalog")
    @Retry(name = "catalog", fallbackMethod = "failed")
    public List<ProductSnapshot> byIds(Collection<Long> ids) {
        return Downstream.data(http.post().uri("/internal/products/by-ids")
                .body(Map.of("ids", List.copyOf(ids))).retrieve().body(SNAPSHOTS), "Catalog");
    }

    @SuppressWarnings("unused")
    private List<ProductSnapshot> failed(Collection<?> keys, Throwable t) {
        throw Downstream.fail("Catalog", t);
    }

    public record ProductSnapshot(Long productId, String slug, String name, String image, String categorySlug,
                                  String subcategorySlug, boolean soldByWeight, boolean active,
                                  List<Variant> variants, List<OptionGroup> optionGroups) {
        public List<Variant> variants() {
            return variants == null ? List.of() : variants;
        }

        public List<OptionGroup> optionGroups() {
            return optionGroups == null ? List.of() : optionGroups;
        }
    }

    public record Variant(Long variantId, String code, String label, Integer grams, BigDecimal price,
                          BigDecimal compareAt, String sku, String pricePoint) {}

    public record OptionGroup(String code, String label, String type, List<Choice> choices) {
        public List<Choice> choices() {
            return choices == null ? List.of() : choices;
        }
    }

    public record Choice(String code, String label, BigDecimal price) {}
}
