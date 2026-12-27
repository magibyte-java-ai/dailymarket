package com.dailymarket.notification.client;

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

/** dm-customer-app-service GET /internal/customers/{id}: e-mail, phone and language for delivering a notification. */
@Component
public class CustomerClient {

    private static final Logger log = LoggerFactory.getLogger(CustomerClient.class);

    public record CustomerContact(Long customerId, String fullName, String email, String phone, String language, String status) {}

    private final RestClient http;

    public CustomerClient(ServiceClients clients) {
        this.http = clients.forService("customer");
    }

    /** Read path: when dm-customer-app-service is down the notification is still stored in-app; e-mail/SMS fail with NO_ADDRESS. */
    @CircuitBreaker(name = "customer", fallbackMethod = "contactUnavailable")
    @Retry(name = "customer")
    public Optional<CustomerContact> contact(Long customerId) {
        ApiResponse<CustomerContact> body = http.get().uri("/internal/customers/{id}", customerId)
                .retrieve().body(new ParameterizedTypeReference<ApiResponse<CustomerContact>>() {});
        return Optional.ofNullable(body == null ? null : body.data());
    }

    @SuppressWarnings("unused")
    private Optional<CustomerContact> contactUnavailable(Long customerId, Throwable ex) {
        log.warn("Customer {} contact details unavailable: {}", customerId, ex.toString());
        return Optional.empty();
    }
}
