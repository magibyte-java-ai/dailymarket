package com.dailymarket.order.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** dm-loyalty-app-service adapter: wallet and points balances (only when the shopper uses them). */
@Component
public class LoyaltyClient {

    private static final ParameterizedTypeReference<ApiResponse<Balances>> BALANCES = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public LoyaltyClient(ServiceClients clients) {
        this.http = clients.forService("loyalty");
    }

    @CircuitBreaker(name = "loyalty")
    @Retry(name = "loyalty", fallbackMethod = "failed")
    public Balances balances(Long customerId) {
        return Downstream.data(http.get().uri("/internal/customers/{id}/balances", customerId).retrieve().body(BALANCES), "Loyalty");
    }

    @SuppressWarnings("unused")
    private Balances failed(Long customerId, Throwable t) {
        throw Downstream.fail("Loyalty", t);
    }

    public record Balances(BigDecimal walletBalance, int pointsAvailable, BigDecimal pointValue, int minPointsToRedeem,
                           BigDecimal maxRedeemRatio) {}
}
