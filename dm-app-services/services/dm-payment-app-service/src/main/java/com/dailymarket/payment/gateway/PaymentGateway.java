package com.dailymarket.payment.gateway;

import java.math.BigDecimal;
import java.util.Map;

/**
 * The payment gateway behind dm-payment-app-service. Business code only talks to this interface; {@link Ipay88Gateway}
 * is the iPay88 adapter (with a sandbox mode for dev and tests).
 */
public interface PaymentGateway {

    /** Builds the redirect (signed form posted by the browser to the gateway's entry page). */
    Redirect redirect(RedirectRequest request);

    /** Verifies the signature of a payment result (browser return or backend post). */
    boolean verifyResult(ResultSignature result);

    /** Expected signature of a payment result; used by verifyResult and by sandbox tooling. */
    String resultSignature(ResultSignature result);

    /** Asks the gateway whether the payment really went through (never trust the browser alone). */
    Requery requery(String refNo, BigDecimal amount);

    /** Captures part or all of an authorisation. */
    Result capture(String gatewayTransactionId, String refNo, BigDecimal amount);

    /** Releases (part of) an authorisation that will not be captured. */
    Result voidAuthorization(String gatewayTransactionId, String refNo, BigDecimal amount);

    /** Sends money back to the original payment method. */
    Result refund(String gatewayTransactionId, String refNo, String refundNumber, BigDecimal amount);

    record RedirectRequest(String refNo, String paymentId, BigDecimal amount, String currency, String description,
                           String userName, String userEmail, String userContact) {
        public RedirectRequest(String refNo, String paymentId, BigDecimal amount, String currency, String description) {
            this(refNo, paymentId, amount, currency, description, null, null, null);
        }
    }

    record Redirect(String url, Map<String, String> formFields) {}

    /** status "1" = success, "0" = failed (iPay88 convention). */
    record ResultSignature(String paymentId, String refNo, BigDecimal amount, String currency, String status, String signature) {}

    /** completed=false means the gateway accepted the request but settles it later (refund stays "processing"). */
    record Result(String reference, boolean completed, Map<String, Object> raw) {}

    /** {@code paid}: confirmed; {@code pending}: not final yet (retry later); otherwise failed. {@code answer}: raw reply. */
    record Requery(boolean paid, boolean pending, String answer) {}
}
