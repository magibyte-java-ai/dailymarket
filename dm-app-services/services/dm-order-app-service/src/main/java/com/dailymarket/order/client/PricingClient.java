package com.dailymarket.order.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** dm-pricing-app-service adapter: {@code POST /internal/quotes}. The only source of prices for an order. */
@Component
public class PricingClient {

    private static final ParameterizedTypeReference<ApiResponse<QuoteResponse>> QUOTE = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public PricingClient(ServiceClients clients) {
        this.http = clients.forService("pricing");
    }

    @CircuitBreaker(name = "pricing")
    @Retry(name = "pricing", fallbackMethod = "failed")
    public QuoteResponse quote(QuoteRequest request) {
        return Downstream.data(http.post().uri("/internal/quotes").body(request).retrieve().body(QUOTE), "Pricing");
    }

    @SuppressWarnings("unused")
    private QuoteResponse failed(QuoteRequest request, Throwable t) {
        throw Downstream.fail("Pricing", t);
    }

    public record QuoteRequest(Long customerId, String couponCode, BigDecimal shipping, int pointsUsed,
                               BigDecimal pointsAmount, BigDecimal walletAmount, boolean persist, List<QuoteLine> lines) {}

    public record QuoteLine(Long productId, String productSlug, String categorySlug, Long variantId, int quantity,
                            BigDecimal unitPrice, BigDecimal optionsPrice, BigDecimal lineTotal) {}

    public record Promotion(String id, String name, BigDecimal amount) {}

    public record QuoteResponse(String quoteId, BigDecimal subtotal, BigDecimal discount, List<Promotion> promotions,
                                BigDecimal promoTotal, BigDecimal shipping, BigDecimal sst, BigDecimal taxRate,
                                Integer pointsUsed, BigDecimal pointsAmount, BigDecimal walletAmount, BigDecimal total,
                                String couponCode, Boolean couponValid, String couponMessage) {
        public List<Promotion> promotions() {
            return promotions == null ? List.of() : promotions;
        }
    }
}
