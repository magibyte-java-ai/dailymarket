package com.dailymarket.customer.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * dm-order-app-service, for Admin › Customers and the PDPA export. Contracts dm-customer-app-service needs (see the report):
 * <ul>
 *   <li>{@code POST /internal/customers/order-stats} {customerIds: [..≤500]} →
 *       [{customerId, orders, spent, lastOrderAt}]: orders = every order, spent = Σ final totals of orders that are
 *       not canceled, lastOrderAt = newest createdAt (null when none). Customers without orders may be omitted.</li>
 *   <li>{@code GET /internal/customers/{customerId}/orders?limit=50} → [OrderSummary] newest first (the api-spec's
 *       OrderSummary: id, status, customerStatus, createdAt, total, itemCount, firstItem, paymentStatus, fulfilment).</li>
 * </ul>
 * Read paths: Optional.empty() when dm-order-app-service is unavailable (circuit breaker + retry).
 */
@Component
public class OrderClient {

    private static final Logger log = LoggerFactory.getLogger(OrderClient.class);
    public static final int STATS_BATCH = 500;

    private final RestClient http;

    public OrderClient(ServiceClients clients) {
        this.http = clients.forService("order");
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OrderStats(Long customerId, Integer orders, BigDecimal spent, OffsetDateTime lastOrderAt) {}

    @CircuitBreaker(name = "order", fallbackMethod = "noStats")
    @Retry(name = "order")
    public Optional<Map<Long, OrderStats>> stats(Collection<Long> customerIds) {
        if (customerIds.isEmpty()) return Optional.of(Map.of());
        ApiResponse<List<OrderStats>> res = http.post().uri("/internal/customers/order-stats").body(Map.of("customerIds", customerIds))
                .retrieve().body(new ParameterizedTypeReference<ApiResponse<List<OrderStats>>>() {});
        List<OrderStats> list = res == null || res.data() == null ? List.of() : res.data();
        return Optional.of(list.stream().filter(s -> s.customerId() != null)
                .collect(Collectors.toMap(OrderStats::customerId, Function.identity(), (a, b) -> a)));
    }

    @SuppressWarnings("unused")
    private Optional<Map<Long, OrderStats>> noStats(Collection<Long> customerIds, Throwable t) {
        log.warn("Order stats unavailable: {}", t.toString());
        return Optional.empty();
    }

    @CircuitBreaker(name = "order", fallbackMethod = "noOrders")
    @Retry(name = "order")
    public Optional<List<Map<String, Object>>> ordersOf(Long customerId, int limit) {
        ApiResponse<List<Map<String, Object>>> res = http.get()
                .uri(b -> b.path("/internal/customers/{id}/orders").queryParam("limit", limit).build(customerId))
                .retrieve().body(new ParameterizedTypeReference<ApiResponse<List<Map<String, Object>>>>() {});
        return Optional.of(res == null || res.data() == null ? List.of() : res.data());
    }

    @SuppressWarnings("unused")
    private Optional<List<Map<String, Object>>> noOrders(Long customerId, int limit, Throwable t) {
        log.warn("Orders of customer {} unavailable: {}", customerId, t.toString());
        return Optional.empty();
    }
}
