package com.dailymarket.notification.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * dm-order-app-service GET /internal/orders/{orderNumber}: shipment events carry no customer id, and the "packed" message
 * shows the final total. No fallback: the Kafka listener retries (and finally dead-letters) instead of guessing.
 */
@Component
public class OrderClient {

    public record OrderRef(Long orderId, String orderNumber, Long customerId, String status, BigDecimal total) {}

    private final RestClient http;

    public OrderClient(ServiceClients clients) {
        this.http = clients.forService("order");
    }

    @CircuitBreaker(name = "order")
    @Retry(name = "order")
    public OrderRef byNumber(String orderNumber) {
        ApiResponse<OrderRef> body = http.get().uri("/internal/orders/{n}", orderNumber)
                .retrieve().body(new ParameterizedTypeReference<ApiResponse<OrderRef>>() {});
        return body == null ? null : body.data();
    }
}
