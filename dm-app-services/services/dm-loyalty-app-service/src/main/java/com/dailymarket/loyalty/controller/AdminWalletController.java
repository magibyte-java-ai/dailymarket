package com.dailymarket.loyalty.controller;

import com.dailymarket.loyalty.dto.LoyaltyDtos.WalletAdjustRequest;
import com.dailymarket.loyalty.dto.LoyaltyDtos.WalletAdjustResponse;
import com.dailymarket.loyalty.service.WalletService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** admin.customers.wallet: POST /admin/customers/{id}/wallet (Idempotency-Key friendly). */
@RestController
@PreAuthorize(Roles.IS_ADMIN)
public class AdminWalletController {

    private final WalletService wallet;

    public AdminWalletController(WalletService wallet) {
        this.wallet = wallet;
    }

    @PostMapping("/admin/customers/{id}/wallet")
    public ResponseEntity<ApiResponse<WalletAdjustResponse>> adjust(@PathVariable String id, @Valid @RequestBody WalletAdjustRequest req,
                                                                    CurrentUser user,
                                                                    @RequestHeader(value = "Idempotency-Key", required = false) String key) {
        WalletAdjustResponse res = wallet.adjust(id, req, user, key);
        return ResponseEntity.created(URI.create("/admin/customers/" + id + "/wallet/" + res.txn().id())).body(ApiResponse.of(res));
    }
}
