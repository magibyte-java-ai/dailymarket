package com.dailymarket.order.controller;

import com.dailymarket.order.dto.CheckoutDtos.PlaceOrderRequest;
import com.dailymarket.order.dto.CheckoutDtos.PlaceOrderResponse;
import com.dailymarket.order.dto.CheckoutDtos.ValidateCheckoutRequest;
import com.dailymarket.order.dto.CheckoutDtos.ValidateCheckoutResponse;
import com.dailymarket.order.service.CheckoutService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** Shopper endpoints (guest or customer): checkout.validate, orders.create. */
@RestController
@RequiredArgsConstructor
public class CheckoutController {

    private final CheckoutService checkout;

    @PostMapping("/checkout/validate")
    public ApiResponse<ValidateCheckoutResponse> validate(@Valid @RequestBody ValidateCheckoutRequest body, CurrentUser user,
                                                          @RequestHeader(value = "X-Cart-Id", required = false) String cartId) {
        return ApiResponse.of(checkout.validate(body, user, cartId));
    }

    /** 201 {@code { order, next: "pay" | "done", payment: { next: "redirect" | "none" } }}. Send Idempotency-Key. */
    @PostMapping("/orders")
    public ResponseEntity<ApiResponse<PlaceOrderResponse>> place(@Valid @RequestBody PlaceOrderRequest body, CurrentUser user,
                                                                 @RequestHeader(value = "X-Cart-Id", required = false) String cartId,
                                                                 @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        PlaceOrderResponse res = checkout.place(body, user, cartId, key);
        return ResponseEntity.created(URI.create("/orders/" + res.order().id())).body(ApiResponse.of(res));
    }
}