package com.dailymarket.care.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** dm-order-app-service GET /internal/orders/{orderNumber} (CONVENTIONS §4). Used on a write path: no fallback. */
@Component
public class OrderClient {

    private static final ParameterizedTypeReference<ApiResponse<OrderView>> TYPE = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public OrderClient(ServiceClients clients) {
        this.http = clients.forService("order");
    }

    @CircuitBreaker(name = "order")
    @Retry(name = "order")
    public Optional<OrderView> find(String orderNumber) {
        try {
            ApiResponse<OrderView> res = http.get().uri("/internal/orders/{n}", orderNumber).retrieve().body(TYPE);
            return Optional.ofNullable(res == null ? null : res.data());
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }

    public record OrderView(Long orderId, UUID publicId, String orderNumber, Long customerId, String status,
                            OffsetDateTime createdAt, OffsetDateTime deliveredAt, String paymentMethod, BigDecimal total,
                            List<Item> items) {}

    public record Item(Long orderItemId, Long productId, Long variantId, String name, Integer quantity, BigDecimal lineTotal) {}
}