package com.dailymarket.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * {@code dm.payment.ipay88.*} (env {@code IPAY88_*}). The merchant key is a secret: it comes only from the environment
 * ({@code IPAY88_MERCHANT_KEY}); application-dev.yml has a dev default.
 *
 * @param sandbox            true = no server-to-server calls to iPay88: requery says "paid", capture / void / refund
 *                           succeed locally with SBX references (dev, CI). The browser still goes to {@code entryUrl}
 * @param cardPaymentId      iPay88 PaymentId for credit/debit cards (FPX banks and e-wallets: payment_providers.gateway_code,
 *                           else the defaults in {@code Ipay88Gateway#DEFAULT_PAYMENT_IDS})
 * @param requeryUrl         backend confirmation (enquiry.asp)
 * @param captureUrl         card pre-auth capture (merchant API)
 * @param voidUrl            card void (merchant API)
 * @param refundUrl          refund request (merchant API)
 * @param storefrontReturnUrl the storefront page iPay88's browser POST is turned into a GET for ({@code /payment/return})
 */
@ConfigurationProperties(prefix = "dm.payment.ipay88")
public record Ipay88Properties(
        String merchantCode, String merchantKey, String entryUrl, String responseUrl, String backendUrl,
        boolean sandbox, String cardPaymentId, String requeryUrl, String captureUrl, String voidUrl, String refundUrl,
        String storefrontReturnUrl) {

    public static final String LIVE_BASE = "https://payment.ipay88.com.my";

    @ConstructorBinding
    public Ipay88Properties {
        if (merchantCode == null || merchantCode.isBlank()) merchantCode = "M0000";
        if (entryUrl == null || entryUrl.isBlank()) entryUrl = LIVE_BASE + "/epayment/entry.asp";
        if (cardPaymentId == null || cardPaymentId.isBlank()) cardPaymentId = "2";
        if (requeryUrl == null || requeryUrl.isBlank()) requeryUrl = LIVE_BASE + "/epayment/enquiry.asp";
        if (captureUrl == null || captureUrl.isBlank()) captureUrl = LIVE_BASE + "/ePayment/WebService/CaptureAPI/Capture";
        if (voidUrl == null || voidUrl.isBlank()) voidUrl = LIVE_BASE + "/ePayment/WebService/VoidAPI/Void";
        if (refundUrl == null || refundUrl.isBlank()) refundUrl = LIVE_BASE + "/ePayment/WebService/RefundAPI/Refund";
        if (storefrontReturnUrl == null || storefrontReturnUrl.isBlank()) storefrontReturnUrl = "https://www.dailymarket.com.my/payment/return";
    }

    /** The original seven settings (tests, older configs). */
    public Ipay88Properties(String merchantCode, String merchantKey, String entryUrl, String responseUrl, String backendUrl,
                            boolean sandbox, String cardPaymentId) {
        this(merchantCode, merchantKey, entryUrl, responseUrl, backendUrl, sandbox, cardPaymentId, null, null, null, null, null);
    }
}
