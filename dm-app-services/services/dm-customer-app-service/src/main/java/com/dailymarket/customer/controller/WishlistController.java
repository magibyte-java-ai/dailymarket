package com.dailymarket.customer.controller;

import com.dailymarket.customer.dto.AccountDtos.ProductSummary;
import com.dailymarket.customer.dto.AccountDtos.WishlistToggleRequest;
import com.dailymarket.customer.dto.AccountDtos.WishlistToggleResponse;
import com.dailymarket.customer.service.WishlistService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** wishlist.get / wishlist.toggle */
@RestController
@RequestMapping("/wishlist")
@PreAuthorize(Roles.IS_CUSTOMER)
public class WishlistController {

    private final WishlistService wishlist;

    public WishlistController(WishlistService wishlist) {
        this.wishlist = wishlist;
    }

    @GetMapping
    public ApiResponse<List<ProductSummary>> list(CurrentUser user) {
        return ApiResponse.of(wishlist.list(user.requireCustomerId()));
    }

    @PutMapping("/{productId}")
    public ApiResponse<WishlistToggleResponse> toggle(CurrentUser user, @PathVariable String productId,
                                                      @Valid @RequestBody(required = false) WishlistToggleRequest req) {
        return ApiResponse.of(wishlist.toggle(user.requireCustomerId(), productId, req == null ? null : req.saved()));
    }
}
