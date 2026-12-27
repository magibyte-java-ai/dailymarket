package com.dailymarket.cart.client;

import com.dailymarket.cart.client.ClientModels.AutomaticPromotion;
import com.dailymarket.cart.client.ClientModels.CouponValidateRequest;
import com.dailymarket.cart.client.ClientModels.CouponValidation;
import com.dailymarket.cart.client.ClientModels.Quote;
import com.dailymarket.cart.client.ClientModels.QuoteRequest;
import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.web.ApiResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** dm-pricing-app-service: POST /internal/quotes, POST /internal/coupons/validate. */
@Component
public class PricingClient {

    private static final ParameterizedTypeReference<ApiResponse<Quote>> QUOTE = new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<ApiResponse<CouponValidation>> VALIDATION = new ParameterizedTypeReference<>() {};

    private final RestClient http;

    public PricingClient(ServiceClients clients) {
        this.http = clients.forService("pricing");
    }

    @CircuitBreaker(name = "pricing")
    @Retry(name = "pricing")
    public Quote quote(QuoteRequest request) {
        ApiResponse<Quote> res = http.post().uri("/internal/quotes").body(request).retrieve().body(QUOTE);
        return res == null ? null : res.data();
    }

    @CircuitBreaker(name = "pricing")
    @Retry(name = "pricing")
    public CouponValidation validateCoupon(CouponValidateRequest request) {
        ApiResponse<CouponValidation> res = http.post().uri("/internal/coupons/validate").body(request).retrieve().body(VALIDATION);
        return res == null ? null : res.data();
    }

    /**
     * GET /promotions/automatic (the public storefront list), for the promotion badge on cart lines. Cached for
     * 60 s per pod and language; the caller treats a failure as "no badges".
     */
    @CircuitBreaker(name = "pricing")
    public List<AutomaticPromotion> automaticPromotions() {
        String lang = String.valueOf(LocaleContextHolder.getLocale().getLanguage());
        Cached c = automatic.get(lang);
        long now = System.currentTimeMillis();
        if (c != null && now - c.at() < 60_000) return c.list();
        ApiResponse<List<AutomaticPromotion>> res = http.get().uri("/promotions/automatic").retrieve().body(AUTOMATIC);
        List<AutomaticPromotion> list = res == null || res.data() == null ? List.of() : List.copyOf(res.data());
        automatic.put(lang, new Cached(now, list));
        return list;
    }

    private record Cached(long at, List<AutomaticPromotion> list) {}

    private static final ParameterizedTypeReference<ApiResponse<List<AutomaticPromotion>>> AUTOMATIC = new ParameterizedTypeReference<>() {};
    private final Map<String, Cached> automatic = new ConcurrentHashMap<>();
}
