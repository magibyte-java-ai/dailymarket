package com.dailymarket.loyalty.controller;

import com.dailymarket.loyalty.dto.LoyaltyDtos.Activity;
import com.dailymarket.loyalty.dto.LoyaltyDtos.Balances;
import com.dailymarket.loyalty.repository.ReferralCodeRepository;
import com.dailymarket.loyalty.service.PointsService;
import com.dailymarket.loyalty.service.WalletService;
import com.dailymarket.platform.web.ApiResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Internal (service → service) reads: balances (CONVENTIONS §4) and the activity used by dm-customer-app-service. */
@RestController
public class InternalBalancesController {

    static final int MAX_LIMIT = 1000;

    private final PointsService points;
    private final WalletService wallet;
    private final ReferralCodeRepository codes;

    public InternalBalancesController(PointsService points, WalletService wallet, ReferralCodeRepository codes) {
        this.points = points;
        this.wallet = wallet;
        this.codes = codes;
    }

    @GetMapping("/internal/customers/{customerId}/balances")
    public ApiResponse<Balances> balances(@PathVariable Long customerId) {
        return ApiResponse.of(points.balances(customerId));
    }

    /**
     * {@code GET /internal/customers/{customerId}/activity?limit=20} → { wallet: WalletView, points: PointsView,
     * referralCode }. Admin › Customers (wallet balance, recent wallet activity, points) and the PDPA export
     * (limit=1000). Unknown customers get an empty wallet and 0 points.
     */
    @GetMapping("/internal/customers/{customerId}/activity")
    public ApiResponse<Activity> activity(@PathVariable Long customerId, @RequestParam(defaultValue = "20") int limit) {
        int n = Math.max(1, Math.min(limit, MAX_LIMIT));
        return ApiResponse.of(new Activity(wallet.get(customerId, n), points.get(customerId, n),
                codes.findByCustomerId(customerId).map(c -> c.getCode()).orElse(null)));
    }
}
