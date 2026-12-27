package com.dailymarket.delivery.controller;

import com.dailymarket.delivery.dto.CustomerLocationResponse;
import com.dailymarket.delivery.dto.FeeRequest;
import com.dailymarket.delivery.dto.FeeResponse;
import com.dailymarket.delivery.service.LocationService;
import com.dailymarket.delivery.service.QuoteService;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Service-to-service API (CONVENTIONS §4). */
@RestController
public class InternalDeliveryController {

    private final QuoteService quotes;
    private final LocationService locations;

    public InternalDeliveryController(QuoteService quotes, LocationService locations) {
        this.quotes = quotes;
        this.locations = locations;
    }

    @PostMapping("/internal/delivery/fee")
    public ApiResponse<FeeResponse> fee(@Valid @RequestBody FeeRequest req) {
        return ApiResponse.of(quotes.fee(req));
    }

    @GetMapping("/internal/customers/{customerId}/location")
    public ApiResponse<CustomerLocationResponse> location(@PathVariable long customerId) {
        return ApiResponse.of(locations.customerLocation(customerId));
    }
}