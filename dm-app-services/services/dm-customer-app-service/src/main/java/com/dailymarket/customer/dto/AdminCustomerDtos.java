package com.dailymarket.customer.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import lombok.Builder;

public final class AdminCustomerDtos {
    private AdminCustomerDtos() {}

    /**
     * admin.customers.list row. email/phone come from dm-identity-app-service, orders/spent/last from dm-order-app-service; they
     * are null when that service can't be reached (phone then falls back to the preferred address's phone).
     */
    @Builder
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record CustomerRow(
            String id, String name, String email, String phone, Integer orders, BigDecimal spent, OffsetDateTime last,
            boolean blocked, String status, String lang, String location, OffsetDateTime createdAt) {}

    /** wallet.txns of the admin page: type refund|referral|credit|debit|spend. */
    public record WalletTxn(String id, String type, BigDecimal amount, String note, OffsetDateTime at) {}

    /**
     * admin.customers.get: the row's fields plus orders (OrderSummary list), orderCount, wallet, walletTxns, points,
     * notes, addresses, blockedReason. wallet/points are null when dm-loyalty-app-service is unavailable (balancesAvailable).
     */
    @Builder
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record CustomerDetail(
            String id, String name, String displayName, String email, String phone, BigDecimal spent, OffsetDateTime last,
            boolean blocked, String status, String lang, OffsetDateTime createdAt, String blockedReason,
            List<Map<String, Object>> orders, Integer orderCount, boolean ordersAvailable,
            BigDecimal wallet, List<WalletTxn> walletTxns, Integer points, boolean balancesAvailable,
            List<NoteView> notes, List<AddressDtos.AddressResponse> addresses,
            AccountDtos.Location location, String substitution, AccountDtos.Consents consents) {}

    public record UpdateRequest(Boolean blocked, String reason, String name, String lang) {}

    public record UpdateResponse(String id, boolean blocked, String status) {}

    /** The note is cut to 500 characters, like the storefront back office. */
    public record NoteRequest(@NotBlank(message = "Write a note first.") @Size(max = 5000, message = "Keep notes under 500 characters") String text) {}

    public record NoteView(int index, String text, String by, OffsetDateTime at, String visibleTo) {}
}
