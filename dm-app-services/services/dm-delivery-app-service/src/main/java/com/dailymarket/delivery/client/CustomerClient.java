package com.dailymarket.delivery.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.Optional;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/**
 * dm-customer-app-service internal API (CONVENTIONS §4): the shopper's chosen location is kept on the customer profile.
 * {@code PUT /internal/customers/{id}/location} body {@code {postcode, zoneId, label}}; {@code GET /internal/customers/{id}}
 * returns {@code location: {postcode, zoneId, label}} or null. The area ("Kuala Lumpur") is not part of that contract.
 */
@Component
public class CustomerClient {

    private static final ParameterizedTypeReference<ApiResponse<CustomerView>> TYPE = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public CustomerClient(ServiceClients clients) {
        this.http = clients.forService("customer");
    }

    @CircuitBreaker(name = "customer")
    @Retry(name = "customer")
    public Optional<SavedLocation> location(long customerId) {
        try {
            ApiResponse<CustomerView> res = http.get().uri("/internal/customers/{id}", customerId).retrieve().body(TYPE);
            return Optional.ofNullable(res == null || res.data() == null ? null : res.data().location())
                    .filter(l -> l.postcode() != null);
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }

    /** Write path: no fallback, a failure reaches the caller as 503. */
    @CircuitBreaker(name = "customer")
    @Retry(name = "customer")
    public void saveLocation(long customerId, SavedLocation location) {
        http.put().uri("/internal/customers/{id}/location", customerId).body(location).retrieve().toBodilessEntity();
    }

    public record CustomerView(Long customerId, String fullName, SavedLocation location) {}

    /** zoneId is the zone code ("A"); label is the location name ("Mont Kiara"). */
    public record SavedLocation(String postcode, String zoneId, String label) {}
}