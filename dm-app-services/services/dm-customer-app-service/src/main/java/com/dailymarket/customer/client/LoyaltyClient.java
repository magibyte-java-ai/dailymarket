package com.dailymarket.customer.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * dm-loyalty-app-service (read paths: degrade to "unavailable"):
 * {@code GET /internal/customers/{id}/balances} and {@code GET /internal/customers/{id}/activity?limit=} (wallet with
 * recent txns, points with history, referral code) for Admin › Customers and the PDPA export.
 */
@Component
public class LoyaltyClient {

    private static final Logger log = LoggerFactory.getLogger(LoyaltyClient.class);

    private final RestClient http;

    public LoyaltyClient(ServiceClients clients) {
        this.http = clients.forService("loyalty");
    }

    public record Balances(BigDecimal walletBalance, Integer pointsAvailable, BigDecimal pointValue,
                           Integer minPointsToRedeem, BigDecimal maxRedeemRatio) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WalletTxn(String id, String type, BigDecimal amount, String note, String ref, OffsetDateTime at) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Wallet(BigDecimal balance, String currency, Boolean frozen, List<WalletTxn> txns) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Points(Integer balance, Integer pending, BigDecimal valueRM, String tier, List<Map<String, Object>> txns) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Activity(Wallet wallet, Points points, String referralCode) {}

    @CircuitBreaker(name = "loyalty", fallbackMethod = "noBalances")
    @Retry(name = "loyalty")
    public Optional<Balances> balances(Long customerId) {
        ApiResponse<Balances> body = http.get().uri("/internal/customers/{id}/balances", customerId)
                .retrieve()
                .body(new ParameterizedTypeReference<ApiResponse<Balances>>() {});
        return Optional.ofNullable(body == null ? null : body.data());
    }

    @SuppressWarnings("unused")
    private Optional<Balances> noBalances(Long customerId, Throwable t) {
        log.warn("Loyalty balances unavailable for customer {}: {}", customerId, t.toString());
        return Optional.empty();
    }

    @CircuitBreaker(name = "loyalty", fallbackMethod = "noActivity")
    @Retry(name = "loyalty")
    public Optional<Activity> activity(Long customerId, int limit) {
        ApiResponse<Activity> body = http.get()
                .uri(b -> b.path("/internal/customers/{id}/activity").queryParam("limit", limit).build(customerId))
                .retrieve()
                .body(new ParameterizedTypeReference<ApiResponse<Activity>>() {});
        return Optional.ofNullable(body == null ? null : body.data());
    }

    @SuppressWarnings("unused")
    private Optional<Activity> noActivity(Long customerId, int limit, Throwable t) {
        log.warn("Loyalty activity unavailable for customer {}: {}", customerId, t.toString());
        return Optional.empty();
    }
}
