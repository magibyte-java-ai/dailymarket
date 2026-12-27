package com.dailymarket.payment.controller;

import com.dailymarket.payment.dto.PaymentDtos.PaymentByOrderView;
import com.dailymarket.payment.dto.PaymentDtos.RefundTotalsRequest;
import com.dailymarket.payment.service.RefundService;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Service-to-service API (CONVENTIONS §4), never routed by the gateway. */
@RestController
public class InternalPaymentController {

    private final RefundService refunds;

    public InternalPaymentController(RefundService refunds) {
        this.refunds = refunds;
    }

    @GetMapping("/internal/payments/by-order/{orderId}")
    public ApiResponse<PaymentByOrderView> byOrder(@PathVariable Long orderId) {
        return ApiResponse.of(refunds.byOrder(orderId));
    }

    /** {@code {orderIds: [..]}} → {@code {"<orderId>": refunded}} (dm-order-app-service sales report and CSV). */
    @PostMapping("/internal/payments/refund-totals")
    public ApiResponse<Map<String, BigDecimal>> refundTotals(@Valid @RequestBody RefundTotalsRequest body) {
        return ApiResponse.of(refunds.refundTotals(body.orderIds()));
    }
}