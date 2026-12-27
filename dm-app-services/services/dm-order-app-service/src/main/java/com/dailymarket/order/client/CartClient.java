package com.dailymarket.order.client;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** dm-cart-app-service adapter: {@code GET /internal/carts/{cartId}} (checkout) and {@code POST /cart/items} (reorder). */
@Component
public class CartClient {

    private static final ParameterizedTypeReference<ApiResponse<CartSnapshot>> CART = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<ApiResponse<Map<String, Object>>> PUBLIC_CART = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public CartClient(ServiceClients clients) {
        this.http = clients.forService("cart");
    }

    @CircuitBreaker(name = "cart")
    @Retry(name = "cart", fallbackMethod = "cartFailed")
    public CartSnapshot get(String cartId) {
        return Downstream.data(http.get().uri("/internal/carts/{id}", cartId).retrieve().body(CART), "Cart");
    }

    /**
     * Adds one line to the caller's cart through dm-cart-app-service's public API (the caller's token / X-Cart-Id are
     * forwarded). 4xx answers (OUT_OF_STOCK, MAX_QTY...) come back as HttpClientErrorException for the caller to
     * report per line. Not retried: adding is not idempotent.
     */
    @CircuitBreaker(name = "cart", fallbackMethod = "addFailed")
    public Map<String, Object> addItem(AddItem item) {
        return Downstream.data(http.post().uri("/cart/items").body(item).retrieve().body(PUBLIC_CART), "Cart");
    }

    @SuppressWarnings("unused")
    private CartSnapshot cartFailed(String cartId, Throwable t) {
        if (t instanceof HttpClientErrorException e && e.getStatusCode().value() == 404) {
            throw ApiException.businessRule("CART_EMPTY", "Your cart is empty.");
        }
        throw Downstream.fail("Cart", t);
    }

    @SuppressWarnings("unused")
    private Map<String, Object> addFailed(AddItem item, Throwable t) {
        throw Downstream.fail("Cart", t);
    }

    /** POST /cart/items body (api-spec cart.addItem). */
    public record AddItem(String productId, String variantId, int qty, String cut, List<String> addons) {}

    /** The cart as dm-cart-app-service returns it internally (Cart shape + customerId + ids + meta). */
    public record CartSnapshot(String id, Long customerId, List<CartLine> lines, String coupon, Meta meta,
                               Map<String, Object> totals) {
        public List<CartLine> lines() {
            return lines == null ? List.of() : lines;
        }
    }

    public record Meta(String couponCode, Boolean usePoints, Boolean useWallet, String substitutionDefault) {}

    public record LineProduct(String id, String name, String image, String variantLabel) {}

    /**
     * A cart line. {@code productId}/{@code variantId} are numeric ids on the internal endpoint; older carts may
     * still carry the public slug / variant code there, so both are accepted.
     */
    public record CartLine(String key, Object productId, Object variantId, String productSlug, String sku, Integer qty,
                           Boolean selected, BigDecimal unitPrice, BigDecimal optionsExtra, BigDecimal lineTotal,
                           Boolean soldByWeight, Integer estGrams, String substitution, String cut, List<String> addons,
                           LineProduct product) {

        public boolean isSelected() {
            return selected == null || selected;
        }

        public int quantity() {
            return qty == null ? 0 : qty;
        }

        public String slug() {
            if (productSlug != null && !productSlug.isBlank()) return productSlug;
            if (productId instanceof String s && !isNumeric(s)) return s;
            return product != null ? product.id() : null;
        }

        public Long numericProductId() {
            return asLong(productId);
        }

        public Long numericVariantId() {
            return asLong(variantId);
        }

        public String variantCode() {
            return variantId instanceof String s && !isNumeric(s) ? s : null;
        }

        public List<String> addonsOrEmpty() {
            return addons == null ? List.of() : addons;
        }

        private static Long asLong(Object v) {
            if (v instanceof Number n) return n.longValue();
            if (v instanceof String s && isNumeric(s)) return Long.valueOf(s);
            return null;
        }

        private static boolean isNumeric(String s) {
            return !s.isEmpty() && s.chars().allMatch(Character::isDigit);
        }
    }
}
