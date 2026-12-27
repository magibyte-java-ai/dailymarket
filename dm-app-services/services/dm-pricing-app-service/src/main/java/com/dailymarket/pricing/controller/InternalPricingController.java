package com.dailymarket.pricing.controller;

import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.pricing.dto.CouponValidateRequest;
import com.dailymarket.pricing.dto.CouponValidation;
import com.dailymarket.pricing.dto.QuoteRequest;
import com.dailymarket.pricing.dto.QuoteResponse;
import com.dailymarket.pricing.service.CouponService;
import com.dailymarket.pricing.service.QuoteService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Service-to-service contracts (CONVENTIONS §4). */
@RestController
@RequestMapping("/internal")
public class InternalPricingController {

    private final QuoteService quotes;
    private final CouponService coupons;

    public InternalPricingController(QuoteService quotes, CouponService coupons) {
        this.quotes = quotes;
        this.coupons = coupons;
    }

    @PostMapping("/quotes")
    public ApiResponse<QuoteResponse> quote(@Valid @RequestBody QuoteRequest body) {
        return ApiResponse.of(quotes.quote(body));
    }

    @PostMapping("/coupons/validate")
    public ApiResponse<CouponValidation> validate(@Valid @RequestBody CouponValidateRequest body) {
        return ApiResponse.of(coupons.validate(body));
    }
}
