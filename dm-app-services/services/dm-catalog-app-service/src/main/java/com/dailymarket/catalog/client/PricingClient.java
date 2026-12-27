package com.dailymarket.catalog.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * dm-pricing-app-service, read path only: the promotions running now ({@code GET /promotions/automatic}, public), used for
 * the admin products list's "on promotion" column and filter. Degrades to "no promotions".
 */
@Component
public class PricingClient {

    private static final Logger log = LoggerFactory.getLogger(PricingClient.class);

    /** The members the catalogue needs (pricing's AutomaticPromotionView): product slugs and category slugs. */
    public record LivePromotion(String id, String category, List<String> categories, List<String> productIds) {

        public boolean covers(String productSlug, String categorySlug) {
            if (productIds != null && productIds.contains(productSlug)) return true;
            return (categories != null && categories.contains(categorySlug)) || (category != null && category.equals(categorySlug));
        }
    }

    private final RestClient http;

    public PricingClient(ServiceClients clients) {
        this.http = clients.forService("pricing");
    }

    @CircuitBreaker(name = "pricing")
    @Retry(name = "pricing", fallbackMethod = "none")
    public List<LivePromotion> livePromotions() {
        ApiResponse<List<LivePromotion>> res = http.get().uri("/promotions/automatic")
                .retrieve()
                .body(new ParameterizedTypeReference<ApiResponse<List<LivePromotion>>>() {});
        return res == null || res.data() == null ? List.of() : res.data();
    }

    List<LivePromotion> none(Throwable t) {
        log.debug("Promotions unavailable ({}); showing none", t.toString());
        Degraded.mark();
        return List.of();
    }
}
