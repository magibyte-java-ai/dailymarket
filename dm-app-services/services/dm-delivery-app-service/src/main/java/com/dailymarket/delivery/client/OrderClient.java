package com.dailymarket.delivery.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** dm-order-app-service GET /internal/orders/{orderNumber} (CONVENTIONS §4). */
@Component
public class OrderClient {

    private static final ParameterizedTypeReference<ApiResponse<OrderView>> TYPE = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public OrderClient(ServiceClients clients) {
        this.http = clients.forService("order");
    }

    /** Empty when the order doesn't exist. Other failures propagate (→ 503 problem). */
    @CircuitBreaker(name = "order")
    @Retry(name = "order")
    public Optional<OrderView> find(String orderNumber) {
        try {
            ApiResponse<OrderView> res = http.get().uri("/internal/orders/{n}", orderNumber).retrieve().body(TYPE);
            return Optional.ofNullable(res == null ? null : res.data());
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }

    /**
     * The §4 shape plus additive members dm-order-app-service may send: {@code contact} (guest tracking check),
     * {@code paymentStatus}, and (CONTRACT GAP, reported) {@code history}, {@code address}, {@code refunds},
     * {@code pickupStoreCode} for the full tracking panel. Missing members arrive as null and are degraded around.
     */
    public record OrderView(Long orderId, UUID publicId, String orderNumber, Long customerId, String status,
                            OffsetDateTime createdAt, OffsetDateTime deliveredAt, String paymentMethod, BigDecimal total,
                            Fulfilment fulfilment, List<Item> items, Contact contact, String paymentStatus,
                            List<HistoryEntry> history, Address address, List<Refund> refunds, String pickupStoreCode) {

        public OrderView(Long orderId, UUID publicId, String orderNumber, Long customerId, String status,
                         OffsetDateTime createdAt, OffsetDateTime deliveredAt, String paymentMethod, BigDecimal total,
                         Fulfilment fulfilment, List<Item> items, Contact contact) {
            this(orderId, publicId, orderNumber, customerId, status, createdAt, deliveredAt, paymentMethod, total, fulfilment,
                    items, contact, null, null, null, null, null);
        }
    }

    public record Fulfilment(String type, String method, LocalDate date, String slotCode, String postcode) {}

    public record Item(Long orderItemId, Long productId, Long variantId, String name, Integer quantity, BigDecimal lineTotal) {}

    public record Contact(String fullName, String email, String phone) {}

    /** Status change: by = customer | staff | system. */
    public record HistoryEntry(String status, OffsetDateTime at, String by, String note) {}

    public record Address(String fullName, String phone, String line1, String line2, String city, String postcode) {}

    /** to = wallet | original; status = processing | completed. */
    public record Refund(BigDecimal amount, String status, String to, OffsetDateTime at) {}
}