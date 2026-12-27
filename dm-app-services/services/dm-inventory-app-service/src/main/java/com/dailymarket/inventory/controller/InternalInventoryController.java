package com.dailymarket.inventory.controller;

import com.dailymarket.inventory.dto.InventoryDtos.Availability;
import com.dailymarket.inventory.dto.InventoryDtos.AvailabilityRequest;
import com.dailymarket.inventory.service.AvailabilityService;
import com.dailymarket.inventory.service.StockAlertService;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Service-to-service contract (CONVENTIONS §4). */
@RestController
public class InternalInventoryController {

    private final AvailabilityService availability;
    private final StockAlertService alerts;

    public InternalInventoryController(AvailabilityService availability, StockAlertService alerts) {
        this.availability = availability;
        this.alerts = alerts;
    }

    @PostMapping("/internal/availability")
    public ApiResponse<List<Availability>> availability(@Valid @RequestBody AvailabilityRequest body) {
        return ApiResponse.of(availability.check(body.lines()));
    }

    /**
     * Has this customer asked to be told when the product is back in stock (and not been told yet)?
     * dm-catalog-app-service sets the product page's {@code stockAlert} from this.
     */
    @GetMapping("/internal/stock-alerts/subscribed")
    public ApiResponse<Boolean> subscribed(@RequestParam long customerId, @RequestParam long productId) {
        return ApiResponse.of(alerts.isWaiting(customerId, productId));
    }
}
