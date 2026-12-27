package com.dailymarket.pricing.controller;

import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.pricing.dto.AutomaticPromotionView;
import com.dailymarket.pricing.dto.PromoView;
import com.dailymarket.pricing.service.CouponService;
import com.dailymarket.pricing.service.PromotionService;
import java.time.Duration;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** promos.list (shopper) and catalog.promotions (public). */
@RestController
@RequestMapping("/promotions")
public class PromotionController {

    private final CouponService coupons;
    private final PromotionService promotions;

    public PromotionController(CouponService coupons, PromotionService promotions) {
        this.coupons = coupons;
        this.promotions = promotions;
    }

    /** promos.list: codes with this shopper's usage (personal: never cached). */
    @GetMapping
    public ResponseEntity<ApiResponse<List<PromoView>>> list(CurrentUser user, @RequestParam(required = false) String state) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(coupons.listForShopper(user, state)));
    }

    /** catalog.promotions: automatic promotions live today. */
    @GetMapping("/automatic")
    public ResponseEntity<ApiResponse<List<AutomaticPromotionView>>> automatic() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic().staleWhileRevalidate(Duration.ofSeconds(300)))
                .body(ApiResponse.of(promotions.automatic()));
    }
}
