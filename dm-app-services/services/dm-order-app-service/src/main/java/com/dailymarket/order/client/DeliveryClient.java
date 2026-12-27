package com.dailymarket.order.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * dm-delivery-app-service adapter: {@code POST /internal/delivery/fee} (fee, zone, date / slot availability) and the public
 * {@code GET /pickup-stores} (store name and address for the order view).
 */
@Component
public class DeliveryClient {

    private static final Logger log = LoggerFactory.getLogger(DeliveryClient.class);
    private static final ParameterizedTypeReference<ApiResponse<FeeResponse>> FEE = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<ApiResponse<PickupStores>> STORES = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public DeliveryClient(ServiceClients clients) {
        this.http = clients.forService("delivery");
    }

    @CircuitBreaker(name = "delivery")
    @Retry(name = "delivery", fallbackMethod = "failed")
    public FeeResponse fee(FeeRequest request) {
        return Downstream.data(http.post().uri("/internal/delivery/fee").body(request).retrieve().body(FEE), "Delivery");
    }

    /** Read path: degrades to an empty list (the view then shows the store code only). */
    @CircuitBreaker(name = "delivery")
    @Retry(name = "delivery", fallbackMethod = "noStores")
    public List<Store> pickupStores() {
        ApiResponse<PickupStores> res = http.get().uri("/pickup-stores").retrieve().body(STORES);
        return res == null || res.data() == null || res.data().stores() == null ? List.of() : res.data().stores();
    }

    @SuppressWarnings("unused")
    private FeeResponse failed(FeeRequest request, Throwable t) {
        throw Downstream.fail("Delivery", t);
    }

    @SuppressWarnings("unused")
    private List<Store> noStores(Throwable t) {
        log.debug("Pickup stores unavailable: {}", t.toString());
        return List.of();
    }

    public record FeeRequest(Long customerId, String postcode, String method, BigDecimal subtotal, LocalDate date,
                             String slotCode, String pickupStoreCode) {}

    /**
     * The fee contract (CONVENTIONS §4). {@code date} (the delivery date the method lands on, e.g. the next delivery
     * day for Normal Delivery) and {@code zoneName} are optional additions: absent, Normal Delivery has no date.
     */
    public record FeeResponse(BigDecimal fee, BigDecimal freeOver, boolean available, Boolean slotAvailable,
                              Long zoneId, String reason, LocalDate date, String zoneName) {

        public FeeResponse(BigDecimal fee, BigDecimal freeOver, boolean available, Boolean slotAvailable, Long zoneId, String reason) {
            this(fee, freeOver, available, slotAvailable, zoneId, reason, null, null);
        }
    }

    public record Store(String id, String name, String address, String hours) {}

    public record PickupStores(List<Store> stores, List<String> slots, List<Object> dates) {}
}
