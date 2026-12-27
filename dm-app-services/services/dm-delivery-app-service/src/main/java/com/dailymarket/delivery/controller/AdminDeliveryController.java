package com.dailymarket.delivery.controller;

import com.dailymarket.delivery.dto.AssignDriverRequest;
import com.dailymarket.delivery.dto.DeliverySettingsDto;
import com.dailymarket.delivery.dto.ShipmentResponse;
import com.dailymarket.delivery.dto.ShipmentStatusRequest;
import com.dailymarket.delivery.service.DeliverySettingsService;
import com.dailymarket.delivery.service.ShipmentService;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** admin.delivery.get/save, admin.orders.assignDriver and the shipment status action. */
@RestController
@PreAuthorize(Roles.IS_ADMIN)
public class AdminDeliveryController {

    private final DeliverySettingsService settings;
    private final ShipmentService shipments;

    public AdminDeliveryController(DeliverySettingsService settings, ShipmentService shipments) {
        this.settings = settings;
        this.shipments = shipments;
    }

    /** Admin › Delivery needs the "settings" staff permission (or "*"), like the storefront's requireAdmin(request, "settings"). */
    static final String CAN_MANAGE_SETTINGS = "hasRole('ADMIN') and (hasAuthority('settings') or hasAuthority('*'))";

    @GetMapping("/admin/delivery-settings")
    @PreAuthorize(CAN_MANAGE_SETTINGS)
    public ApiResponse<DeliverySettingsDto> get() {
        return ApiResponse.of(settings.get());
    }

    @PutMapping("/admin/delivery-settings")
    @PreAuthorize(CAN_MANAGE_SETTINGS)
    public ApiResponse<DeliverySettingsDto> save(@RequestBody DeliverySettingsDto body) {
        return ApiResponse.of(settings.save(body));
    }

    @PutMapping("/admin/orders/{id}/driver")
    public ApiResponse<ShipmentResponse> assignDriver(@PathVariable("id") String orderNumber, @Valid @RequestBody AssignDriverRequest body) {
        return ApiResponse.of(shipments.assignDriver(orderNumber, body));
    }

    /** Not in api.js (no driver app yet): staff move the shipment on. */
    @PatchMapping("/admin/orders/{id}/shipment")
    public ApiResponse<ShipmentResponse> updateShipment(@PathVariable("id") String orderNumber, @Valid @RequestBody ShipmentStatusRequest body) {
        return ApiResponse.of(shipments.updateStatus(orderNumber, body));
    }
}