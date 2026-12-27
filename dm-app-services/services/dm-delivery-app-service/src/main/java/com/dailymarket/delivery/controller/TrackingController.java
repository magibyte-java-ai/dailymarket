package com.dailymarket.delivery.controller;

import com.dailymarket.delivery.dto.TrackingInfo;
import com.dailymarket.delivery.service.TrackingService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.ApiResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** orders.track (shopper): owners, guests with ?contact=, staff. */
@RestController
public class TrackingController {

    private final TrackingService tracking;

    public TrackingController(TrackingService tracking) {
        this.tracking = tracking;
    }

    @GetMapping("/orders/{id}/tracking")
    public ResponseEntity<ApiResponse<TrackingInfo>> track(@PathVariable("id") String orderNumber,
                                                           @RequestParam(required = false) String contact, CurrentUser user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(tracking.track(orderNumber, contact, user)));
    }
}