package com.dailymarket.payment.client;

import com.dailymarket.payment.dto.PaymentDtos.SavedCard;
import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * dm-customer-app-service adapter: the shopper's saved cards ({@code GET /me/cards}, their token is forwarded). Read path:
 * no cards when dm-customer-app-service doesn't answer (the shopper can still pay with a new card).
 */
@Component
public class CustomerClient {

    private static final Logger log = LoggerFactory.getLogger(CustomerClient.class);
    private static final ParameterizedTypeReference<ApiResponse<List<SavedCard>>> CARDS = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public CustomerClient(ServiceClients clients) {
        this.http = clients.forService("customer");
    }

    @CircuitBreaker(name = "customer", fallbackMethod = "noCards")
    public List<SavedCard> cards() {
        ApiResponse<List<SavedCard>> res = http.get().uri("/me/cards").retrieve().body(CARDS);
        return res == null || res.data() == null ? List.of() : res.data();
    }

    @SuppressWarnings("unused")
    private List<SavedCard> noCards(Throwable t) {
        log.debug("Saved cards unavailable: {}", t.toString());
        return List.of();
    }
}