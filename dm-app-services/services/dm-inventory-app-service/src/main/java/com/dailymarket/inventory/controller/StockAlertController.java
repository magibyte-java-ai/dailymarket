package com.dailymarket.inventory.controller;

import com.dailymarket.inventory.dto.InventoryDtos.StockAlertRequest;
import com.dailymarket.inventory.dto.InventoryDtos.StockAlertView;
import com.dailymarket.inventory.service.StockAlertService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** stock.notify / stock.unnotify (customer). {id} is the product slug. */
@RestController
@PreAuthorize(Roles.IS_CUSTOMER)
public class StockAlertController {

    private final StockAlertService alerts;

    public StockAlertController(StockAlertService alerts) {
        this.alerts = alerts;
    }

    @PostMapping("/products/{id}/stock-alerts")
    public ResponseEntity<ApiResponse<StockAlertView>> notify(@PathVariable String id, CurrentUser user,
                                                             @Valid @RequestBody(required = false) StockAlertRequest body) {
        StockAlertView view = alerts.subscribe(user.requireCustomerId(), id, body == null ? null : body.channels());
        return ResponseEntity.created(URI.create("/products/" + id + "/stock-alerts")).body(ApiResponse.of(view));
    }

    @DeleteMapping("/products/{id}/stock-alerts")
    public ResponseEntity<Void> unnotify(@PathVariable String id, CurrentUser user) {
        alerts.unsubscribe(user.requireCustomerId(), id);
        return ResponseEntity.noContent().build();
    }
}
