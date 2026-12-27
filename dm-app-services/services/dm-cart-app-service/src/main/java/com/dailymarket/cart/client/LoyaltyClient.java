package com.dailymarket.cart.client;

import com.dailymarket.cart.client.ClientModels.Balances;
import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** dm-loyalty-app-service: GET /internal/customers/{id}/balances. */
@Component
public class LoyaltyClient {

    private static final ParameterizedTypeReference<ApiResponse<Balances>> TYPE = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public LoyaltyClient(ServiceClients clients) {
        this.http = clients.forService("loyalty");
    }

    @CircuitBreaker(name = "loyalty")
    @Retry(name = "loyalty")
    public Balances balances(long customerId) {
        ApiResponse<Balances> res = http.get().uri("/internal/customers/{id}/balances", customerId).retrieve().body(TYPE);
        return res == null ? null : res.data();
    }
}
