package com.dailymarket.order.controller;

import com.dailymarket.order.dto.InternalOrderDto;
import com.dailymarket.order.dto.OrderDtos.OrderView;
import com.dailymarket.order.dto.OrderDtos.PaymentMethodChange;
import com.dailymarket.order.service.OrderService;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Service-to-service (CONVENTIONS §4). Guarded by the internal token / network policy, never routed by the gateway. */
@RestController
@RequestMapping("/internal/orders")
@RequiredArgsConstructor
public class InternalOrderController {

    private final OrderService orders;

    @GetMapping("/by-id/{orderId}")
    public ApiResponse<InternalOrderDto> byId(@PathVariable Long orderId) {
        return ApiResponse.of(orders.internalById(orderId));
    }

    @GetMapping("/{orderNumber}")
    public ApiResponse<InternalOrderDto> byNumber(@PathVariable String orderNumber) {
        return ApiResponse.of(orders.internalByNumber(orderNumber));
    }

    /** The customer's Order view (dm-payment-app-service: payments.update returns it). */
    @GetMapping("/{orderNumber}/view")
    public ApiResponse<OrderView> view(@PathVariable String orderNumber) {
        return ApiResponse.of(orders.internalView(orderNumber));
    }

    /** dm-payment-app-service: the shopper chose another payment method for an unpaid order. 204. */
    @PutMapping("/{orderNumber}/payment-method")
    public ResponseEntity<Void> paymentMethod(@PathVariable String orderNumber, @Valid @RequestBody PaymentMethodChange body) {
        orders.changePaymentMethod(orderNumber, body);
        return ResponseEntity.noContent().build();
    }
}