package com.dailymarket.identity.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * dm-customer-app-service GET /internal/customers/{id}: the display name and language for the session's User and the
 * token's {@code name} claim (identity doesn't store names). Read path: degrades to "no profile".
 */
@Component
public class CustomerClient {

    private static final Logger log = LoggerFactory.getLogger(CustomerClient.class);

    public record CustomerProfile(Long customerId, String fullName, String email, String phone, String language, String status) {}

    private final RestClient http;

    public CustomerClient(ServiceClients clients) {
        this.http = clients.forService("customer");
    }

    @CircuitBreaker(name = "customer", fallbackMethod = "noProfile")
    @Retry(name = "customer")
    public Optional<CustomerProfile> profile(Long customerId) {
        ApiResponse<CustomerProfile> body = http.get().uri("/internal/customers/{id}", customerId)
                .retrieve().body(new ParameterizedTypeReference<ApiResponse<CustomerProfile>>() {});
        return Optional.ofNullable(body == null ? null : body.data());
    }

    @SuppressWarnings("unused")
    private Optional<CustomerProfile> noProfile(Long customerId, Throwable ex) {
        log.debug("No profile for customer {}: {}", customerId, ex.toString());
        return Optional.empty();
    }
}
