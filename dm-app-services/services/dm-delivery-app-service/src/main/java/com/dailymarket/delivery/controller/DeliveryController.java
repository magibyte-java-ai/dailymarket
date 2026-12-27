package com.dailymarket.delivery.controller;

import com.dailymarket.delivery.dto.CalendarResponse;
import com.dailymarket.delivery.dto.PickupStoresResponse;
import com.dailymarket.delivery.dto.QuoteResponse;
import com.dailymarket.delivery.dto.SlotView;
import com.dailymarket.delivery.service.QuoteService;
import com.dailymarket.platform.web.ApiResponse;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** delivery.quote, delivery.calendar, delivery.slots (shopper) and delivery.pickupStores (public). */
@RestController
public class DeliveryController {

    private final QuoteService quotes;

    public DeliveryController(QuoteService quotes) {
        this.quotes = quotes;
    }

    @GetMapping("/delivery/quote")
    public ApiResponse<QuoteResponse> quote(@RequestParam(required = false) String postcode, @RequestParam(required = false) BigDecimal subtotal) {
        return ApiResponse.of(quotes.quote(postcode, subtotal));
    }

    @GetMapping("/delivery/calendar")
    public ApiResponse<CalendarResponse> calendar(@RequestParam(required = false) String postcode, @RequestParam(required = false) String method,
                                                  @RequestParam(required = false) String month,
                                                  @RequestParam(required = false) String store) {
        return ApiResponse.of(quotes.calendar(postcode, method, month, store));
    }

    @GetMapping("/delivery/slots")
    public ApiResponse<List<SlotView>> slots(@RequestParam(required = false) String postcode, @RequestParam(required = false) String method,
                                             @RequestParam(required = false) String date,
                                             @RequestParam(required = false) String store) {
        return ApiResponse.of(quotes.slots(postcode, method, date, store));
    }

    @GetMapping("/pickup-stores")
    public ResponseEntity<ApiResponse<PickupStoresResponse>> pickupStores() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic().staleWhileRevalidate(Duration.ofSeconds(300)))
                .body(ApiResponse.of(quotes.pickupStores()));
    }
}