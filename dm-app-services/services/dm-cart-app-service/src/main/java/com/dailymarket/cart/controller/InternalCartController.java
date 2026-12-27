package com.dailymarket.cart.controller;

import com.dailymarket.cart.dto.CartDtos.InternalCart;
import com.dailymarket.cart.service.CartService;
import com.dailymarket.platform.web.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** GET /internal/carts/{cartId} (CONVENTIONS §4), used by dm-order-app-service at checkout. */
@RestController
public class InternalCartController {

    private final CartService carts;

    public InternalCartController(CartService carts) {
        this.carts = carts;
    }

    @GetMapping("/internal/carts/{cartId}")
    public ApiResponse<InternalCart> cart(@PathVariable String cartId) {
        return ApiResponse.of(carts.internal(cartId));
    }
}
