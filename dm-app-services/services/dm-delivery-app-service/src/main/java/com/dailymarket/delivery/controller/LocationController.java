package com.dailymarket.delivery.controller;

import com.dailymarket.delivery.dto.LocationView;
import com.dailymarket.delivery.dto.SetLocationRequest;
import com.dailymarket.delivery.dto.SetLocationResponse;
import com.dailymarket.delivery.service.LocationService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.time.Duration;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class LocationController {

    private final LocationService locations;

    public LocationController(LocationService locations) {
        this.locations = locations;
    }

    /** delivery.locations (public). */
    @GetMapping("/locations")
    public ResponseEntity<ApiResponse<List<LocationView>>> search(@RequestParam(required = false) String q) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic().staleWhileRevalidate(Duration.ofSeconds(300)))
                .body(ApiResponse.of(locations.search(q)));
    }

    /** delivery.setLocation (shopper). */
    @PutMapping("/me/location")
    public ApiResponse<SetLocationResponse> setLocation(CurrentUser user, @Valid @RequestBody SetLocationRequest req) {
        return ApiResponse.of(locations.setLocation(user, req));
    }
}