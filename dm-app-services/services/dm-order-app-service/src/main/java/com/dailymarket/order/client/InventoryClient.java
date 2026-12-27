package com.dailymarket.order.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** dm-inventory-app-service adapter: {@code POST /internal/availability} (fast fail before placing an order). */
@Component
public class InventoryClient {

    private static final ParameterizedTypeReference<ApiResponse<List<Availability>>> AVAILABILITY = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public InventoryClient(ServiceClients clients) {
        this.http = clients.forService("inventory");
    }

    @CircuitBreaker(name = "inventory")
    @Retry(name = "inventory", fallbackMethod = "failed")
    public List<Availability> availability(AvailabilityRequest request) {
        return Downstream.data(http.post().uri("/internal/availability").body(request).retrieve().body(AVAILABILITY), "Inventory");
    }

    @SuppressWarnings("unused")
    private List<Availability> failed(AvailabilityRequest request, Throwable t) {
        throw Downstream.fail("Inventory", t);
    }

    public record AvailabilityRequest(List<Line> lines) {}

    public record Line(Long productId, Long variantId, int quantity, Integer grams) {}

    public record Availability(Long productId, Long variantId, String unit, BigDecimal available, boolean inStock, boolean low) {}
}
