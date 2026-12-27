package com.dailymarket.payment.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** dm-order-app-service adapter. Write paths never guess: a failure is 404, the dm-order-app-service problem, or 503. */
@Component
public class OrderClient {

    private static final Logger log = LoggerFactory.getLogger(OrderClient.class);
    private static final ParameterizedTypeReference<ApiResponse<OrderView>> ORDER = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<ApiResponse<Map<String, Object>>> VIEW = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public OrderClient(ServiceClients clients) {
        this.http = clients.forService("order");
    }

    @CircuitBreaker(name = "order")
    @Retry(name = "order", fallbackMethod = "orderFailed")
    public OrderView getOrder(String orderNumber) {
        ApiResponse<OrderView> res = http.get().uri("/internal/orders/{n}", orderNumber).retrieve().body(ORDER);
        if (res == null || res.data() == null) throw ApiException.unavailable("Order service");
        return res.data();
    }

    /** The customer's Order view ({@code GET /internal/orders/{n}/view}); empty when dm-order-app-service doesn't answer. */
    @CircuitBreaker(name = "order")
    @Retry(name = "order", fallbackMethod = "noView")
    public Optional<Map<String, Object>> view(String orderNumber) {
        ApiResponse<Map<String, Object>> res = http.get().uri("/internal/orders/{n}/view", orderNumber).retrieve().body(VIEW);
        return Optional.ofNullable(res == null ? null : res.data());
    }

    /** "Choose another method": the order's method / provider ({@code PUT /internal/orders/{n}/payment-method}). */
    @CircuitBreaker(name = "order", fallbackMethod = "changeFailed")
    public void changePaymentMethod(String orderNumber, String type, String provider) {
        java.util.Map<String, Object> body = new java.util.HashMap<>();
        body.put("type", type);
        body.put("provider", provider);
        http.put().uri("/internal/orders/{n}/payment-method", orderNumber).body(body).retrieve().toBodilessEntity();
    }

    @SuppressWarnings("unused")
    private OrderView orderFailed(String orderNumber, Throwable t) {
        if (t instanceof ApiException api) throw api;
        if (t instanceof HttpClientErrorException http && http.getStatusCode().value() == HttpStatus.NOT_FOUND.value()) {
            throw ApiException.notFound("order", orderNumber);
        }
        log.warn("dm-order-app-service unavailable for {}: {}", orderNumber, t.toString());
        throw ApiException.unavailable("Order service");
    }

    @SuppressWarnings("unused")
    private Optional<Map<String, Object>> noView(String orderNumber, Throwable t) {
        log.debug("No order view for {}: {}", orderNumber, t.toString());
        return Optional.empty();
    }

    @SuppressWarnings("unused")
    private void changeFailed(String orderNumber, String type, String provider, Throwable t) {
        if (t instanceof HttpClientErrorException http) throw http;   // the platform renders dm-order-app-service's problem
        log.warn("Could not change the payment method of {}: {}", orderNumber, t.toString());
        throw ApiException.unavailable("Order service");
    }
}