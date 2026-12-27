package com.dailymarket.customer.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * dm-delivery-app-service: resolves an address's delivery zone from its postal code with {@code POST /internal/delivery/fee}
 * (method "standard", subtotal 0). Read path, no retry: an unknown zone is shown as null.
 */
@Component
public class DeliveryClient {

    private static final Logger log = LoggerFactory.getLogger(DeliveryClient.class);

    private final RestClient http;

    public DeliveryClient(ServiceClients clients) {
        this.http = clients.forService("delivery");
    }

    /** zoneName is read when dm-delivery-app-service sends it (requested addition to the fee contract). */
    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    public record FeeResponse(BigDecimal fee, BigDecimal freeOver, Boolean available, Boolean slotAvailable,
                              String zoneId, String zoneName, String reason) {}

    public record ZoneRef(String id, String name) {}

    @CircuitBreaker(name = "delivery", fallbackMethod = "noZone")
    public Optional<ZoneRef> zoneFor(Long customerId, String postcode) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customerId", customerId);
        body.put("postcode", postcode);
        body.put("method", "standard");
        body.put("subtotal", BigDecimal.ZERO);
        ApiResponse<FeeResponse> res = http.post().uri("/internal/delivery/fee").body(body)
                .retrieve()
                .body(new ParameterizedTypeReference<ApiResponse<FeeResponse>>() {});
        if (res == null || res.data() == null || res.data().zoneId() == null) return Optional.empty();
        return Optional.of(new ZoneRef(res.data().zoneId(), res.data().zoneName()));
    }

    @SuppressWarnings("unused")
    private Optional<ZoneRef> noZone(Long customerId, String postcode, Throwable t) {
        log.debug("Zone lookup for {} unavailable: {}", postcode, t.toString());
        return Optional.empty();
    }
}
