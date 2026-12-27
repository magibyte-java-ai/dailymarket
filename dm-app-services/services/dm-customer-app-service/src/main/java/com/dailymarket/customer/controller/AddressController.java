package com.dailymarket.customer.controller;

import com.dailymarket.customer.dto.AddressDtos.AddressInput;
import com.dailymarket.customer.dto.AddressDtos.AddressResponse;
import com.dailymarket.customer.dto.AddressDtos.DeleteAddressResponse;
import com.dailymarket.customer.service.AddressService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** account.addresses / saveAddress / deleteAddress. */
@RestController
@RequestMapping("/me/addresses")
@PreAuthorize(Roles.IS_CUSTOMER)
public class AddressController {

    private final AddressService addresses;

    public AddressController(AddressService addresses) {
        this.addresses = addresses;
    }

    @GetMapping
    public ApiResponse<List<AddressResponse>> list(CurrentUser user) {
        return ApiResponse.of(addresses.list(user.requireCustomerId()));
    }

    /** PUT /me/addresses/new creates (201 + Location); PUT /me/addresses/{id} edits (200). */
    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<AddressResponse>> save(CurrentUser user, @PathVariable String id,
                                                             @Valid @RequestBody AddressInput input) {
        AddressService.Saved saved = addresses.save(user.requireCustomerId(), id, input);
        if (saved.created()) {
            return ResponseEntity.created(URI.create("/me/addresses/" + saved.address().id())).body(ApiResponse.of(saved.address()));
        }
        return ResponseEntity.ok(ApiResponse.of(saved.address()));
    }

    /** The api-spec returns { deleted, preferredAddressId }, so this answers 200 with a body. */
    @DeleteMapping("/{id}")
    public ApiResponse<DeleteAddressResponse> delete(CurrentUser user, @PathVariable String id) {
        return ApiResponse.of(addresses.delete(user.requireCustomerId(), id));
    }
}
