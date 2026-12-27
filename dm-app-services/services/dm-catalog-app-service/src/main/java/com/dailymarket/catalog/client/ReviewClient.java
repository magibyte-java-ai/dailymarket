package com.dailymarket.catalog.client;

import com.dailymarket.catalog.dto.ReviewSummary;
import com.dailymarket.catalog.dto.ReviewView;
import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * dm-review-app-service internal API (CONVENTIONS §4). Read path only, so both calls degrade gracefully: when
 * dm-review-app-service is slow or down (or the circuit is open) products show no rating and no reviews instead of failing.
 */
@Component
public class ReviewClient {

    private static final Logger log = LoggerFactory.getLogger(ReviewClient.class);

    private final RestClient http;

    public ReviewClient(ServiceClients clients) {
        this.http = clients.forService("review");
    }

    /** POST /internal/reviews/summaries. Products without reviews may be missing from the result. */
    @CircuitBreaker(name = "review")
    @Retry(name = "review", fallbackMethod = "noSummaries")
    public List<ReviewSummary> summaries(Collection<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) return List.of();
        ApiResponse<List<ReviewSummary>> res = http.post().uri("/internal/reviews/summaries")
                .body(Map.of("productIds", List.copyOf(productIds)))
                .retrieve()
                .body(new ParameterizedTypeReference<ApiResponse<List<ReviewSummary>>>() {});
        return res == null || res.data() == null ? List.of() : res.data();
    }

    /** GET /internal/products/{productId}/reviews?limit= */
    @CircuitBreaker(name = "review")
    @Retry(name = "review", fallbackMethod = "noReviews")
    public List<ReviewView> reviews(Long productId, int limit) {
        ApiResponse<List<ReviewView>> res = http.get().uri("/internal/products/{id}/reviews?limit={limit}", productId, limit)
                .retrieve()
                .body(new ParameterizedTypeReference<ApiResponse<List<ReviewView>>>() {});
        return res == null || res.data() == null ? List.of() : res.data();
    }

    List<ReviewSummary> noSummaries(Collection<Long> productIds, Throwable t) {
        log.debug("Review summaries unavailable ({}); showing none", t.toString());
        Degraded.mark();
        return List.of();
    }

    List<ReviewView> noReviews(Long productId, int limit, Throwable t) {
        log.debug("Reviews for product {} unavailable ({}); showing none", productId, t.toString());
        Degraded.mark();
        return List.of();
    }
}
