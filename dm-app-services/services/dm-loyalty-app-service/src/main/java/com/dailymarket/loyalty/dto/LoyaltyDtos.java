package com.dailymarket.loyalty.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** Requests and responses of wallet.*, points.*, referral.*, admin.customers.wallet and the internal balances API. */
public final class LoyaltyDtos {
    private LoyaltyDtos() {}

    /** admin.customers.wallet txn and the admin customer page: type refund|referral|credit|debit|spend. */
    public record WalletTxn(String id, String type, BigDecimal amount, String note, OffsetDateTime at) {}

    /** wallet.get txn: the admin shape plus ref (order number, refund id, referral code; null for staff entries). */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record MyWalletTxn(String id, String type, BigDecimal amount, String note, String ref, OffsetDateTime at) {}

    /** wallet.get */
    public record WalletView(BigDecimal balance, String currency, boolean frozen, List<MyWalletTxn> txns) {}

    /** points.get txn: type earn|redeem|restore|pending, status pending|available. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record PointsTxn(String id, String type, int points, String note, String ref, String status, LocalDate expiresOn,
                            OffsetDateTime at) {}

    public record PointsRules(int earnPerRM, int redeemPointsPerRM, int minRedeem, BigDecimal maxShareOfItems) {}

    /** points.get: balance = available points; pending = earned on orders not delivered yet. */
    public record PointsView(int balance, int pending, BigDecimal valueRM, String tier, PointsRules rules, List<PointsTxn> txns) {}

    /** reward: what this friend earned the customer (the referral reward once completed, else 0). */
    public record Invite(String name, String status, BigDecimal reward, OffsetDateTime at) {}

    public record Redeemed(String code, String status, OffsetDateTime at) {}

    /** referral.get */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record ReferralView(String code, BigDecimal reward, BigDecimal minOrder, String shareUrl, Redeemed redeemed,
                               BigDecimal earned, List<Invite> invites) {}

    /** to: e-mail or Malaysian mobile number (checked by ReferralService, field "to"). */
    public record InviteRequest(@Size(max = 120, message = "Enter your friend's e-mail or Malaysian mobile number") String to) {}

    public record RedeemRequest(
            @NotBlank(message = "Enter a referral code")
            @Size(max = 40, message = "That referral code is not valid.")
            String code) {}

    public record WalletBalanceView(BigDecimal balance) {}

    public record RedeemResponse(WalletBalanceView wallet, String message, Redeemed referral) {}

    /** admin.customers.wallet. amount: positive adds credit, negative removes it. note is shown to the customer. */
    public record WalletAdjustRequest(
            @NotNull(message = "Enter an amount")
            @DecimalMin(value = "-10000.00", message = "Amount is too large")
            @DecimalMax(value = "10000.00", message = "Amount is too large")
            @Digits(integer = 5, fraction = 2, message = "Use at most 2 decimals")
            BigDecimal amount,
            @Size(max = 300, message = "Keep the reason under 300 characters")
            String note) {}

    public record WalletAdjustResponse(BigDecimal balance, WalletTxn txn, boolean notified) {}

    /** GET /internal/customers/{customerId}/balances (CONVENTIONS §4). */
    public record Balances(BigDecimal walletBalance, int pointsAvailable, BigDecimal pointValue, int minPointsToRedeem,
                           BigDecimal maxRedeemRatio) {}

    /**
     * GET /internal/customers/{customerId}/activity?limit=20: the admin customer page (wallet balance, recent wallet
     * activity, points) and the PDPA data export (dm-customer-app-service).
     */
    public record Activity(WalletView wallet, PointsView points, String referralCode) {}
}
