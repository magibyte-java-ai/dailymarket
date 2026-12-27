package com.dailymarket.gateway.config;

import java.util.function.Function;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.BooleanSpec;
import org.springframework.cloud.gateway.route.builder.Buildable;
import org.springframework.cloud.gateway.route.builder.GatewayFilterSpec;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.cloud.gateway.route.builder.UriSpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;

/**
 * Public API {@code https://api.dailymarket.com.my/v1/...} → services. The {@code /v1} prefix is stripped.
 *
 * <p>Order matters: more specific paths are declared first (e.g. {@code /products/*}{@code /reviews} → review before
 * {@code /products/**} → catalog). Every route gets a circuit breaker (fast 503 problem when a service is down) and a
 * Redis token-bucket rate limit; GET routes also get one retry on connection errors. {@code /internal/**} is never
 * routed, except the admin "send notification" endpoint that the API spec places there.
 */
@Configuration
public class RoutesConfig {

    private final GatewayProperties props;

    public RoutesConfig(GatewayProperties props) {
        this.props = props;
    }

    @Bean
    public RouteLocator routes(RouteLocatorBuilder builder,
                               RedisRateLimiter standardLimiter, RedisRateLimiter authLimiter, RedisRateLimiter adminLimiter,
                               KeyResolver callerKeyResolver) {
        RouteLocatorBuilder.Builder r = builder.routes();

        // ---- identity ----
        r.route("auth", p -> to(p.path("/v1/auth/**"), "identity", authLimiter, callerKeyResolver));
        r.route("jwks", p -> to(p.path("/v1/.well-known/jwks.json"), "identity", standardLimiter, callerKeyResolver));
        r.route("admin-identity", p -> to(p.path("/v1/admin/staff/**", "/v1/admin/staff", "/v1/admin/roles/**", "/v1/admin/roles"), "identity", adminLimiter, callerKeyResolver));

        // ---- specific /orders/* and /products/* sub-resources owned by other services ----
        r.route("order-claims", p -> to(p.path("/v1/orders/*/claims"), "care", standardLimiter, callerKeyResolver));
        r.route("order-payment", p -> to(p.path("/v1/orders/*/payment"), "payment", standardLimiter, callerKeyResolver));
        r.route("order-tracking", p -> to(p.path("/v1/orders/*/tracking"), "delivery", standardLimiter, callerKeyResolver));
        r.route("product-reviews", p -> to(p.path("/v1/products/*/reviews"), "review", standardLimiter, callerKeyResolver));
        r.route("product-stock-alerts", p -> to(p.path("/v1/products/*/stock-alerts"), "inventory", standardLimiter, callerKeyResolver));

        // ---- /me/* sub-resources owned by other services (before /me/** → customer) ----
        r.route("me-orders", p -> to(p.path("/v1/me/orders"), "order", standardLimiter, callerKeyResolver));
        r.route("me-location", p -> to(p.path("/v1/me/location"), "delivery", standardLimiter, callerKeyResolver));
        r.route("me-notifications", p -> to(p.path("/v1/me/notifications/**", "/v1/me/notifications", "/v1/me/notification-preferences"), "notification", standardLimiter, callerKeyResolver));
        r.route("me-claims", p -> to(p.path("/v1/me/claims"), "care", standardLimiter, callerKeyResolver));
        r.route("me-loyalty", p -> to(p.path("/v1/me/wallet", "/v1/me/points", "/v1/me/referral", "/v1/me/referral/**"), "loyalty", standardLimiter, callerKeyResolver));
        r.route("me-customer", p -> to(p.path("/v1/me", "/v1/me/**", "/v1/wishlist", "/v1/wishlist/**"), "customer", standardLimiter, callerKeyResolver));

        // ---- storefront ----
        r.route("catalog", p -> to(p.path("/v1/categories", "/v1/products", "/v1/products/**", "/v1/search", "/v1/search/**", "/v1/graphql"), "catalog", standardLimiter, callerKeyResolver));
        r.route("content", p -> to(p.path("/v1/banners", "/v1/faq", "/v1/pages/**"), "content", standardLimiter, callerKeyResolver));
        r.route("pricing", p -> to(p.path("/v1/promotions", "/v1/promotions/**"), "pricing", standardLimiter, callerKeyResolver));
        r.route("cart", p -> to(p.path("/v1/cart", "/v1/cart/**"), "cart", standardLimiter, callerKeyResolver));
        r.route("checkout-orders", p -> to(p.path("/v1/checkout/**", "/v1/orders", "/v1/orders/**"), "order", standardLimiter, callerKeyResolver));
        // includes the public iPay88 ResponseURL / BackendPost callbacks (/payments/ipay88/response|backend, form posts)
        r.route("payments", p -> to(p.path("/v1/payments/**", "/v1/payment-methods"), "payment", standardLimiter, callerKeyResolver));
        // signed, expiring receipt / packing-slip PDF links
        r.route("documents", p -> to(p.path("/v1/documents/**"), "order", standardLimiter, callerKeyResolver));
        r.route("delivery", p -> to(p.path("/v1/locations", "/v1/delivery/**", "/v1/pickup-stores"), "delivery", standardLimiter, callerKeyResolver));
        r.route("reviews", p -> to(p.path("/v1/reviews/**"), "review", standardLimiter, callerKeyResolver));
        r.route("care", p -> to(p.path("/v1/contact", "/v1/claims/**"), "care", authLimiter, callerKeyResolver));
        r.route("notification-send", p -> to(p.path("/v1/internal/notifications").and().method(HttpMethod.POST), "notification", adminLimiter, callerKeyResolver));

        // ---- admin (specific first) ----
        r.route("admin-customer-wallet", p -> to(p.path("/v1/admin/customers/*/wallet"), "loyalty", adminLimiter, callerKeyResolver));
        r.route("admin-customers", p -> to(p.path("/v1/admin/customers", "/v1/admin/customers/**"), "customer", adminLimiter, callerKeyResolver));
        r.route("admin-order-refunds", p -> to(p.path("/v1/admin/orders/*/refunds"), "payment", adminLimiter, callerKeyResolver));
        r.route("admin-order-driver", p -> to(p.path("/v1/admin/orders/*/driver"), "delivery", adminLimiter, callerKeyResolver));
        r.route("admin-orders", p -> to(p.path("/v1/admin/orders", "/v1/admin/orders/**", "/v1/admin/dashboard", "/v1/admin/reports/**"), "order", adminLimiter, callerKeyResolver));
        r.route("admin-catalog", p -> to(p.path("/v1/admin/products", "/v1/admin/products/**", "/v1/admin/media", "/v1/admin/categories/**", "/v1/admin/product-options"), "catalog", adminLimiter, callerKeyResolver));
        r.route("admin-content", p -> to(p.path("/v1/admin/banners", "/v1/admin/banners/**", "/v1/admin/pages/**", "/v1/admin/faq"), "content", adminLimiter, callerKeyResolver));
        r.route("admin-pricing", p -> to(p.path("/v1/admin/promotions", "/v1/admin/promotions/**", "/v1/admin/coupons", "/v1/admin/coupons/**"), "pricing", adminLimiter, callerKeyResolver));
        r.route("admin-inventory", p -> to(p.path("/v1/admin/inventory", "/v1/admin/inventory/**"), "inventory", adminLimiter, callerKeyResolver));
        r.route("admin-claims", p -> to(p.path("/v1/admin/claims", "/v1/admin/claims/**"), "care", adminLimiter, callerKeyResolver));
        r.route("admin-delivery", p -> to(p.path("/v1/admin/delivery-settings"), "delivery", adminLimiter, callerKeyResolver));
        r.route("admin-reviews", p -> to(p.path("/v1/admin/reviews", "/v1/admin/reviews/**"), "review", adminLimiter, callerKeyResolver));
        r.route("admin-audit", p -> to(p.path("/v1/admin/audit-log"), "audit", adminLimiter, callerKeyResolver));

        return r.build();
    }

    private Buildable<Route> to(BooleanSpec spec, String service,
            RedisRateLimiter limiter, KeyResolver keyResolver) {
        return spec.filters(filters(service, limiter, keyResolver)).uri(props.url(service));
    }

    private Function<GatewayFilterSpec, UriSpec> filters(String service, RedisRateLimiter limiter, KeyResolver keyResolver) {
        return f -> f
                .stripPrefix(1)
                .requestRateLimiter(c -> c.setRateLimiter(limiter).setKeyResolver(keyResolver).setDenyEmptyKey(false))
                .circuitBreaker(c -> c.setName(service).setFallbackUri("forward:/fallback/" + service))
                .retry(c -> c.setRetries(1).setMethods(HttpMethod.GET).setSeries()
                        .setExceptions(java.io.IOException.class, java.util.concurrent.TimeoutException.class));
    }

    // ---- rate limiters (Redis token bucket) ----

    @Bean
    @Primary
    public RedisRateLimiter standardLimiter() {
        return limiter(props.rateLimit().standard());
    }

    @Bean
    public RedisRateLimiter authLimiter() {
        return limiter(props.rateLimit().auth());
    }

    @Bean
    public RedisRateLimiter adminLimiter() {
        return limiter(props.rateLimit().admin());
    }

    private static RedisRateLimiter limiter(GatewayProperties.Limit l) {
        return new RedisRateLimiter(l.replenishRate(), l.burstCapacity(), 1);
    }

    /** Per-user bucket when logged in (JWT sub), per client IP for guests. */
    @Bean
    public KeyResolver callerKeyResolver() {
        return exchange -> exchange.getPrincipal()
                .map(p -> "user:" + p.getName())
                .switchIfEmpty(reactor.core.publisher.Mono.fromSupplier(() -> {
                    String forwarded = exchange.getRequest().getHeaders().getFirst("X-Forwarded-For");
                    if (forwarded != null && !forwarded.isBlank()) return "ip:" + forwarded.split(",")[0].trim();
                    var remote = exchange.getRequest().getRemoteAddress();
                    return "ip:" + (remote == null ? "unknown" : remote.getAddress().getHostAddress());
                }));
    }

}
