package com.dailymarket.customer.controller;

import com.dailymarket.customer.dto.AccountDtos.InternalCustomer;
import com.dailymarket.customer.dto.AccountDtos.LocationRequest;
import com.dailymarket.customer.service.AccountService;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal customer API (CONVENTIONS §4), guarded by the platform's internal token. email/phone are null: they are
 * dm-identity-app-service data and not stored in dm_customer.
 */
@RestController
public class InternalCustomerController {

    private final AccountService account;

    public InternalCustomerController(AccountService account) {
        this.account = account;
    }

    /** { customerId, fullName, email, phone, language, status, location: { postcode, zoneId, label } | null } */
    @GetMapping("/internal/customers/{customerId}")
    public ApiResponse<InternalCustomer> get(@PathVariable Long customerId) {
        return ApiResponse.of(account.internal(customerId));
    }

    /** dm-delivery-app-service's PUT /me/location saves the chosen location here → 204; 404 for unknown customers. */
    @PutMapping("/internal/customers/{customerId}/location")
    public ResponseEntity<Void> setLocation(@PathVariable Long customerId, @Valid @RequestBody LocationRequest req) {
        account.setLocation(customerId, req);
        return ResponseEntity.noContent().build();
    }
}
