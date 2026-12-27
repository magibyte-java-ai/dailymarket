package com.dailymarket.order.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * dm-customer-app-service adapter. The address book and saved cards are read through the customer's own endpoints
 * ({@code GET /me/addresses}, {@code GET /me/cards}; the caller's token is forwarded), the account status through
 * {@code GET /internal/customers/{id}}.
 */
@Component
public class CustomerClient {

    private static final Logger log = LoggerFactory.getLogger(CustomerClient.class);
    private static final ParameterizedTypeReference<ApiResponse<List<Address>>> ADDRESSES = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<ApiResponse<List<Card>>> CARDS = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<ApiResponse<Customer>> CUSTOMER = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public CustomerClient(ServiceClients clients) {
        this.http = clients.forService("customer");
    }

    /** Write path (checkout with a saved address): failures surface as 503, never as "no such address". */
    @CircuitBreaker(name = "customer")
    @Retry(name = "customer", fallbackMethod = "failedList")
    public List<Address> addresses() {
        return Downstream.data(http.get().uri("/me/addresses").retrieve().body(ADDRESSES), "Customer");
    }

    @CircuitBreaker(name = "customer")
    @Retry(name = "customer", fallbackMethod = "failedCards")
    public List<Card> cards() {
        return Downstream.data(http.get().uri("/me/cards").retrieve().body(CARDS), "Customer");
    }

    /** Best effort (account status, staff view): empty when dm-customer-app-service doesn't answer. */
    @CircuitBreaker(name = "customer")
    @Retry(name = "customer", fallbackMethod = "noCustomer")
    public Optional<Customer> customer(Long customerId) {
        ApiResponse<Customer> res = http.get().uri("/internal/customers/{id}", customerId).retrieve().body(CUSTOMER);
        return Optional.ofNullable(res == null ? null : res.data());
    }

    @SuppressWarnings("unused")
    private List<Address> failedList(Throwable t) {
        throw Downstream.fail("Customer", t);
    }

    @SuppressWarnings("unused")
    private List<Card> failedCards(Throwable t) {
        throw Downstream.fail("Customer", t);
    }

    @SuppressWarnings("unused")
    private Optional<Customer> noCustomer(Long customerId, Throwable t) {
        log.debug("No customer {} from dm-customer-app-service: {}", customerId, t.toString());
        return Optional.empty();
    }

    public record Zone(String id, String name) {}

    public record Address(String id, String label, String fullName, String phone, String line1, String line2,
                          String city, String state, String postcode, Boolean preferred, Zone zone) {}

    public record Card(String id, String brand, String last4, String exp) {
        public String label() {
            return brand + " •••• " + last4;
        }
    }

    public record Customer(Long customerId, String fullName, String email, String phone, String language, String status) {
        public boolean blocked() {
            return "blocked".equalsIgnoreCase(status);
        }
    }
}
