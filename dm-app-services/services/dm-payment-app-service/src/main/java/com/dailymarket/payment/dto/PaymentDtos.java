package com.dailymarket.payment.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/** Request and response records of dm-payment-app-service (dm-app-web/src/features/payment/types.ts, mocks payments.ts). */
public final class PaymentDtos {
    private PaymentDtos() {}

    /** payments.methods */
    public record PaymentMethodsResponse(
            List<String> fpxBanks, List<SavedCard> cards, List<String> cardBrands,
            @JsonProperty("eWallets") List<EWallet> eWallets, Cod cod, String gateway) {}

    public record SavedCard(String id, String brand, String last4, String exp) {}

    public record EWallet(String id, String label) {}

    /** {@code reason}: "Not for Self Pickup", "Up to RM300.00 only" (null when available). */
    public record Cod(boolean available, BigDecimal max, String reason) {}

    /**
     * payments.start. {@code method} is optional: without it the order's own method is used; with it the shopper
     * chose another method for an unpaid order (fpx + bank, ewallet + wallet, card [+ cardId], cod).
     */
    public record StartPaymentRequest(
            @NotBlank(message = "Choose an order") @Pattern(regexp = "^DM-[0-9]{6,}$", message = "Order number looks like DM-888801") String orderId,
            @Pattern(regexp = "fpx|card|ewallet|cod", message = "Choose a payment method.") String method,
            @Size(max = 60) String bank,
            @Size(max = 40) String wallet,
            @Size(max = 60) String cardId,
            @DecimalMin(value = "0.00") @Digits(integer = 10, fraction = 2) BigDecimal amount) {}

    /** {@code {url, formFields, method}} (iPay88 redirect) or {@code {status: "cod_due", orderId, order}}. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record StartPaymentResponse(String url, Map<String, String> formFields, String method, String status,
                                       String orderId, Object order) {}

    /** payments.update: the iPay88 result as relayed by the storefront's /payment/return page. */
    public record PaymentResultRequest(
            @NotBlank(message = "status is paid or failed") @Pattern(regexp = "paid|failed|unpaid|1|0", message = "status is paid or failed") String status,
            @Size(max = 100) String transactionId,
            @NotBlank(message = "The payment response has no signature") @Size(max = 200) String signature,
            @Size(max = 20) String paymentId,
            @Size(max = 20) String amount,
            @Size(max = 500) String errDesc) {

        public boolean paid() {
            return "paid".equals(status) || "1".equals(status);
        }
    }

    /** {@code payment.status}: paid | pending | failed | cod_due; {@code status}: the order status. */
    public record PaymentResultResponse(String orderId, PaymentState payment, String status, String message, Object order) {}

    public record PaymentState(String status, String method, OffsetDateTime paidAt) {}

    /** admin.orders.refund; the reason is optional (prototype). */
    public record RefundRequest(
            @NotNull(message = "Enter an amount.") @DecimalMin(value = "0.01", message = "Enter an amount.") @Digits(integer = 10, fraction = 2, message = "Enter an amount.") BigDecimal amount,
            @NotBlank(message = "to is original or wallet") @Pattern(regexp = "original|wallet", message = "to is original or wallet") String to,
            @Size(max = 200) String reason) {}

    /** RefundRecord { id, amount, to, reason, at, status } */
    public record RefundRecord(String id, BigDecimal amount, String to, String reason, OffsetDateTime at, String status) {}

    /** GET /internal/payments/by-order/{orderId} (CONVENTIONS §4). */
    public record PaymentByOrderView(
            String method, String status, BigDecimal authorized, BigDecimal captured, BigDecimal voided,
            BigDecimal refunded, List<RefundItem> refunds) {}

    public record RefundItem(String id, BigDecimal amount, String to, String status, OffsetDateTime at, String reason) {}

    /** POST /internal/payments/refund-totals (dm-order-app-service reports). */
    public record RefundTotalsRequest(@NotNull @Size(max = 5000) List<Long> orderIds) {}
}
