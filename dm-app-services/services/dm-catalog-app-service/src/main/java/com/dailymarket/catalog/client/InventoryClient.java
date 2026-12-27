package com.dailymarket.catalog.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * dm-inventory-app-service (CONVENTIONS §4). Stock levels are owned by inventory; the catalogue shows them.
 * <ul>
 *   <li>{@link #availability}: read path ({@code POST /internal/availability}); degrades to "unknown" (null) so
 *       product pages still render when inventory is down.</li>
 *   <li>{@link #setStock}: write path for the product editor's per-size stock ({@code PATCH /admin/inventory/:slug},
 *       the same call Admin › Inventory makes, with the caller's admin token forwarded). Never faked.</li>
 * </ul>
 */
@Component
public class InventoryClient {

    private static final Logger log = LoggerFactory.getLogger(InventoryClient.class);
    /** inventory accepts up to 500 lines per request. */
    static final int MAX_LINES = 500;

    public record Line(Long productId, Long variantId, int quantity, Integer grams) {}

    /** {@code unit}: each | gram; {@code available} in that unit. */
    public record Availability(Long productId, Long variantId, String unit, int available, boolean inStock, boolean low) {}

    private final RestClient http;

    public InventoryClient(ServiceClients clients) {
        this.http = clients.forService("inventory");
    }

    /** One answer per line, in order; null when inventory can't be reached. */
    @CircuitBreaker(name = "inventory")
    @Retry(name = "inventory", fallbackMethod = "unknown")
    public List<Availability> availability(List<Line> lines) {
        if (lines == null || lines.isEmpty()) return List.of();
        List<Availability> out = new ArrayList<>(lines.size());
        for (int from = 0; from < lines.size(); from += MAX_LINES) {
            List<Line> chunk = lines.subList(from, Math.min(lines.size(), from + MAX_LINES));
            ApiResponse<List<Availability>> res = http.post().uri("/internal/availability")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("lines", chunk))
                    .retrieve()
                    .body(new ParameterizedTypeReference<ApiResponse<List<Availability>>>() {});
            if (res == null || res.data() == null || res.data().size() != chunk.size()) return null;
            out.addAll(res.data());
        }
        return out;
    }

    /** Is the customer waiting for a back-in-stock alert on this product? null when inventory can't be reached. */
    @CircuitBreaker(name = "inventory", fallbackMethod = "alertUnknown")
    public Boolean stockAlert(long customerId, long productId) {
        ApiResponse<Boolean> res = http.get()
                .uri("/internal/stock-alerts/subscribed?customerId={c}&productId={p}", customerId, productId)
                .retrieve()
                .body(new ParameterizedTypeReference<ApiResponse<Boolean>>() {});
        return res == null ? null : res.data();
    }

    Boolean alertUnknown(long customerId, long productId, Throwable t) {
        log.debug("Stock alert state unavailable ({})", t.toString());
        Degraded.mark();
        return null;
    }

    /** Stock unknown: sizes carry {@code stock: null}, which the storefront treats as buyable (checkout reserves). */
    List<Availability> unknown(List<Line> lines, Throwable t) {
        log.debug("Stock levels unavailable ({}); stock shown as unknown", t.toString());
        Degraded.mark();
        return null;
    }

    /**
     * Sets the on-hand stock of one size ({@code variantCode}) or of the product's pool ("all": weighed products,
     * in grams). Throws on failure; callers report it.
     */
    @CircuitBreaker(name = "inventory")
    public void setStock(String productSlug, String variantCode, int stock, String reason) {
        http.patch().uri("/admin/inventory/{slug}", productSlug)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("variantId", variantCode, "stock", stock, "reason", reason))
                .retrieve()
                .toBodilessEntity();
    }
}
