package com.dailymarket.cart.client;

import com.dailymarket.cart.client.ClientModels.Fee;
import com.dailymarket.cart.client.ClientModels.FeeRequest;
import com.dailymarket.cart.client.ClientModels.Location;
import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.Optional;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** dm-delivery-app-service: POST /internal/delivery/fee, GET /internal/customers/{id}/location. */
@Component
public class DeliveryClient {

    private static final ParameterizedTypeReference<ApiResponse<Fee>> FEE = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<ApiResponse<Location>> LOCATION = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public DeliveryClient(ServiceClients clients) {
        this.http = clients.forService("delivery");
    }

    @CircuitBreaker(name = "delivery")
    @Retry(name = "delivery")
    public Fee fee(FeeRequest request) {
        ApiResponse<Fee> res = http.post().uri("/internal/delivery/fee").body(request).retrieve().body(FEE);
        return res == null ? null : res.data();
    }

    /** Empty when the customer has no delivery location (404). */
    @CircuitBreaker(name = "delivery")
    @Retry(name = "delivery")
    public Optional<Location> location(long customerId) {
        try {
            ApiResponse<Location> res = http.get().uri("/internal/customers/{id}/location", customerId).retrieve().body(LOCATION);
            return Optional.ofNullable(res == null ? null : res.data());
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }
}
