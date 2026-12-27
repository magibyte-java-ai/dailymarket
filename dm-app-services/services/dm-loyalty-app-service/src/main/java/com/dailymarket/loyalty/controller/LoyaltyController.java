package com.dailymarket.loyalty.controller;

import com.dailymarket.loyalty.dto.LoyaltyDtos.Invite;
import com.dailymarket.loyalty.dto.LoyaltyDtos.InviteRequest;
import com.dailymarket.loyalty.dto.LoyaltyDtos.PointsView;
import com.dailymarket.loyalty.dto.LoyaltyDtos.RedeemRequest;
import com.dailymarket.loyalty.dto.LoyaltyDtos.RedeemResponse;
import com.dailymarket.loyalty.dto.LoyaltyDtos.ReferralView;
import com.dailymarket.loyalty.dto.LoyaltyDtos.WalletView;
import com.dailymarket.loyalty.service.PointsService;
import com.dailymarket.loyalty.service.ReferralService;
import com.dailymarket.loyalty.service.WalletService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** wallet.get, points.get, referral.get / invite / redeem. */
@RestController
@RequestMapping("/me")
@PreAuthorize(Roles.IS_CUSTOMER)
public class LoyaltyController {

    private final WalletService wallet;
    private final PointsService points;
    private final ReferralService referrals;

    public LoyaltyController(WalletService wallet, PointsService points, ReferralService referrals) {
        this.wallet = wallet;
        this.points = points;
        this.referrals = referrals;
    }

    @GetMapping("/wallet")
    public ApiResponse<WalletView> wallet(CurrentUser user) {
        return ApiResponse.of(wallet.get(user.requireCustomerId()));
    }

    @GetMapping("/points")
    public ApiResponse<PointsView> points(CurrentUser user) {
        return ApiResponse.of(points.get(user.requireCustomerId()));
    }

    @GetMapping("/referral")
    public ApiResponse<ReferralView> referral(CurrentUser user) {
        return ApiResponse.of(referrals.get(user.requireCustomerId()));
    }

    @PostMapping("/referral/invites")
    public ResponseEntity<ApiResponse<Invite>> invite(CurrentUser user, @Valid @RequestBody InviteRequest req) {
        return ResponseEntity.created(URI.create("/me/referral")).body(ApiResponse.of(referrals.invite(user.requireCustomerId(), req)));
    }

    @PostMapping("/referral/redeem")
    public ApiResponse<RedeemResponse> redeem(CurrentUser user, @Valid @RequestBody RedeemRequest req) {
        return ApiResponse.of(referrals.redeem(user.requireCustomerId(), user.name(), req));
    }
}
