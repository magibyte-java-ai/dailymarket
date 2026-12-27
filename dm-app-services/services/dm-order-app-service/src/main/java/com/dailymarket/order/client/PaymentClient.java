package com.dailymarket.order.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * dm-payment-app-service adapter. All calls are on read / best-effort paths and degrade: the order view then omits the
 * refunds, reports count no refunds, and a cash-on-delivery order whose payment record couldn't be created is
 * picked up by dm-payment-app-service when it is next touched.
 */
@Component
public class PaymentClient {

    private static final Logger log = LoggerFactory.getLogger(PaymentClient.class);
    private static final ParameterizedTypeReference<ApiResponse<PaymentSummary>> SUMMARY = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<ApiResponse<Map<String, Object>>> START = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<ApiResponse<Map<String, BigDecimal>>> TOTALS = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public PaymentClient(ServiceClients clients) {
        this.http = clients.forService("payment");
    }

    @CircuitBreaker(name = "payment")
    @Retry(name = "payment", fallbackMethod = "noSummary")
    public Optional<PaymentSummary> byOrder(Long orderId) {
        ApiResponse<PaymentSummary> res = http.get().uri("/internal/payments/by-order/{id}", orderId).retrieve().body(SUMMARY);
        return Optional.ofNullable(res == null ? null : res.data());
    }

    /** payments.start on behalf of the shopper (cash on delivery: records the COD payment, no gateway). */
    @CircuitBreaker(name = "payment", fallbackMethod = "notStarted")
    public Optional<Map<String, Object>> start(Map<String, Object> body) {
        ApiResponse<Map<String, Object>> res = http.post().uri("/payments/ipay88").body(body).retrieve().body(START);
        return Optional.ofNullable(res == null ? null : res.data());
    }

    /** Refunds per order id ({@code POST /internal/payments/refund-totals}); empty map when dm-payment-app-service is down. */
    @CircuitBreaker(name = "payment")
    @Retry(name = "payment", fallbackMethod = "noTotals")
    public Map<Long, BigDecimal> refundTotals(Collection<Long> orderIds) {
        if (orderIds.isEmpty()) return Map.of();
        ApiResponse<Map<String, BigDecimal>> res = http.post().uri("/internal/payments/refund-totals")
                .body(Map.of("orderIds", List.copyOf(orderIds))).retrieve().body(TOTALS);
        if (res == null || res.data() == null) return Map.of();
        Map<Long, BigDecimal> out = new java.util.HashMap<>();
        res.data().forEach((k, v) -> out.put(Long.valueOf(k), v));
        return out;
    }

    @SuppressWarnings("unused")
    private Optional<PaymentSummary> noSummary(Long orderId, Throwable t) {
        log.debug("No payment summary for order {}: {}", orderId, t.toString());
        return Optional.empty();
    }

    @SuppressWarnings("unused")
    private Optional<Map<String, Object>> notStarted(Map<String, Object> body, Throwable t) {
        log.warn("Could not start the payment for {}: {}", body.get("orderId"), t.toString());
        return Optional.empty();
    }

    @SuppressWarnings("unused")
    private Map<Long, BigDecimal> noTotals(Collection<Long> orderIds, Throwable t) {
        log.warn("Refund totals unavailable: {}", t.toString());
        return Map.of();
    }

    public record PaymentSummary(String method, String status, BigDecimal authorized, BigDecimal captured,
                                 BigDecimal voided, BigDecimal refunded, List<Refund> refunds) {
        public List<Refund> refunds() {
            return refunds == null ? List.of() : refunds;
        }
    }

    public record Refund(String id, BigDecimal amount, String to, String status, OffsetDateTime at, String reason) {}
}
