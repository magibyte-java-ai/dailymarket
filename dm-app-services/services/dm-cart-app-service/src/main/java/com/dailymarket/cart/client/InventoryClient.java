package com.dailymarket.cart.client;

import com.dailymarket.cart.client.ClientModels.Availability;
import com.dailymarket.cart.client.ClientModels.AvailabilityLine;
import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.List;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** dm-inventory-app-service: POST /internal/availability. */
@Component
public class InventoryClient {

    private static final ParameterizedTypeReference<ApiResponse<List<Availability>>> TYPE = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public InventoryClient(ServiceClients clients) {
        this.http = clients.forService("inventory");
    }

    @CircuitBreaker(name = "inventory")
    @Retry(name = "inventory")
    public List<Availability> availability(List<AvailabilityLine> lines) {
        ApiResponse<List<Availability>> res = http.post().uri("/internal/availability")
                .body(Map.of("lines", lines)).retrieve().body(TYPE);
        return res == null || res.data() == null ? List.of() : res.data();
    }
}
