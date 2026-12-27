package com.dailymarket.order.controller;

import com.dailymarket.order.dto.OrderDtos.CustomerOrderStats;
import com.dailymarket.order.dto.OrderDtos.CustomerStatsRequest;
import com.dailymarket.order.dto.OrderDtos.OrderSummaryDto;
import com.dailymarket.order.service.OrderService;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** dm-customer-app-service → dm-order-app-service (admin customers page, PDPA data export). Never routed by the gateway. */
@RestController
@RequiredArgsConstructor
public class InternalCustomerOrdersController {

    private final OrderService orders;

    /** {@code {customerIds: [≤500]}} → {@code [{customerId, orders, spent, lastOrderAt}]}. */
    @PostMapping("/internal/customers/order-stats")
    public ApiResponse<List<CustomerOrderStats>> stats(@Valid @RequestBody CustomerStatsRequest body) {
        return ApiResponse.of(orders.customerStats(body.customerIds()));
    }

    /** {@code ?limit=50} → [OrderSummary], newest first (same items as orders.mine). */
    @GetMapping("/internal/customers/{customerId}/orders")
    public ApiResponse<List<OrderSummaryDto>> orders(@PathVariable Long customerId, @RequestParam(defaultValue = "50") int limit) {
        return ApiResponse.of(orders.customerOrders(customerId, limit));
    }
}
