package com.dailymarket.payment.gateway;

import com.dailymarket.payment.config.Ipay88Properties;
import com.dailymarket.platform.error.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * iPay88 (Malaysia) adapter.
 *
 * <p><b>Payment request</b> (browser POSTs the form to {@code entryUrl}, {@code /epayment/entry.asp}): MerchantCode,
 * PaymentId, RefNo (order number), Amount ("78.92"), Currency, ProdDesc, UserName, UserEmail, UserContact,
 * SignatureType SHA256, Signature, ResponseURL, BackendURL. Request signature = SHA-256 hex of
 * {@code MerchantKey + MerchantCode + RefNo + Amount(digits only) + Currency}.
 *
 * <p><b>Payment response</b> (browser POST to ResponseURL, server POST to BackendURL — reply "RECEIVEOK"):
 * signature = SHA-256 hex of {@code MerchantKey + MerchantCode + PaymentId + RefNo + Amount(digits) + Currency + Status}.
 *
 * <p><b>Requery</b> ({@code /epayment/enquiry.asp?MerchantCode=&RefNo=&Amount=}): plain-text answer, "00" = paid,
 * "M88Admin" / "Payment Pending" = not final, anything else ("Record not found", "Incorrect amount",
 * "Payment fail") = not paid. A browser "success" is only trusted after this answers "00".
 *
 * <p><b>Capture / void / refund</b>: form POSTs to the merchant API URLs ({@code IPAY88_CAPTURE_URL},
 * {@code IPAY88_VOID_URL}, {@code IPAY88_REFUND_URL}) signed with SHA-256 of
 * {@code MerchantKey + MerchantCode + TransId + Amount(digits) + Currency}; "00" in the reply = done. Refunds are
 * accepted as "processing" (iPay88 settles them asynchronously; completed on reconciliation). The exact merchant
 * API paths and field names depend on the services enabled on the merchant account: they are configuration.
 *
 * <p><b>Sandbox</b> ({@code IPAY88_SANDBOX=true}, dev / CI): no server-to-server calls — requery answers "00",
 * capture / void / refund complete with {@code SBX-*} references.
 */
@Component
public class Ipay88Gateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(Ipay88Gateway.class);

    /** PaymentId defaults when payment_providers.gateway_code is empty (the merchant account's list wins). */
    public static final Map<String, String> DEFAULT_PAYMENT_IDS = Map.ofEntries(
            Map.entry("maybank2u", "6"), Map.entry("cimb", "7"), Map.entry("publicbank", "8"), Map.entry("rhb", "9"),
            Map.entry("hongleong", "10"), Map.entry("ambank", "11"), Map.entry("bankislam", "12"), Map.entry("bsn", "13"),
            Map.entry("tng", "538"), Map.entry("grabpay", "523"), Map.entry("shopeepay", "801"), Map.entry("boost", "210"));

    private final Ipay88Properties props;
    private final RestClient http;

    public Ipay88Gateway(Ipay88Properties props) {
        this(props, RestClient.builder());
    }

    @Autowired
    public Ipay88Gateway(Ipay88Properties props, RestClient.Builder builder) {
        this.props = props;
        this.http = builder.clone().build();
        if (props.merchantKey() == null || props.merchantKey().isBlank()) {
            throw new IllegalStateException("dm.payment.ipay88.merchant-key is not set (env IPAY88_MERCHANT_KEY)");
        }
        if (props.sandbox()) log.info("iPay88 gateway in SANDBOX mode: no server-to-server calls, no money moves");
    }

    @Override
    public Redirect redirect(RedirectRequest r) {
        String amount = formatAmount(r.amount());
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("MerchantCode", props.merchantCode());
        fields.put("PaymentId", r.paymentId() == null ? "" : r.paymentId());
        fields.put("RefNo", r.refNo());
        fields.put("Amount", amount);
        fields.put("Currency", r.currency());
        fields.put("ProdDesc", r.description());
        if (r.userName() != null) fields.put("UserName", r.userName());
        if (r.userEmail() != null) fields.put("UserEmail", r.userEmail());
        if (r.userContact() != null) fields.put("UserContact", r.userContact());
        fields.put("Remark", "");
        fields.put("Lang", "UTF-8");
        fields.put("SignatureType", "SHA256");
        fields.put("Signature", sha256(props.merchantKey() + props.merchantCode() + r.refNo() + digits(amount) + r.currency()));
        if (props.responseUrl() != null) fields.put("ResponseURL", props.responseUrl());
        if (props.backendUrl() != null) fields.put("BackendURL", props.backendUrl());
        return new Redirect(props.entryUrl(), fields);
    }

    @Override
    public String resultSignature(ResultSignature r) {
        return sha256(props.merchantKey() + props.merchantCode() + nz(r.paymentId()) + r.refNo()
                + digits(formatAmount(r.amount())) + r.currency() + r.status());
    }

    @Override
    public boolean verifyResult(ResultSignature r) {
        if (r.signature() == null) return false;
        return MessageDigest.isEqual(resultSignature(r).getBytes(StandardCharsets.UTF_8),
                r.signature().trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public Requery requery(String refNo, BigDecimal amount) {
        if (props.sandbox()) return new Requery(true, false, "00");
        try {
            String answer = http.get().uri(props.requeryUrl() + "?MerchantCode={m}&RefNo={r}&Amount={a}",
                    props.merchantCode(), refNo, formatAmount(amount)).retrieve().body(String.class);
            String a = answer == null ? "" : answer.trim();
            boolean pending = a.equalsIgnoreCase("M88Admin") || a.toLowerCase().contains("pending");
            return new Requery("00".equals(a), pending, a);
        } catch (RestClientException e) {
            log.warn("iPay88 requery failed for {}: {}", refNo, e.toString());
            return new Requery(false, true, "UNREACHABLE");
        }
    }

    @Override
    public Result capture(String txId, String refNo, BigDecimal amount) {
        if (props.sandbox()) return sandbox("C", amount);
        return merchantApi(props.captureUrl(), txId, refNo, null, amount, "-C");
    }

    @Override
    public Result voidAuthorization(String txId, String refNo, BigDecimal amount) {
        if (props.sandbox()) return sandbox("V", amount);
        return merchantApi(props.voidUrl(), txId, refNo, null, amount, "-V");
    }

    @Override
    public Result refund(String txId, String refNo, String refundNumber, BigDecimal amount) {
        if (props.sandbox()) return sandbox("R", amount);
        if (txId == null) throw ApiException.businessRule("NOT_REFUNDABLE", "This payment has no gateway transaction to refund");
        Result r = merchantApi(props.refundUrl(), txId, refNo, refundNumber, amount, "-R");
        // accepted refunds are settled by iPay88 later: "processing" until reconciliation
        return new Result(r.reference(), false, r.raw());
    }

    /** Signed form POST to a merchant API; "00" in the answer = done. Network errors surface as 503. */
    private Result merchantApi(String url, String txId, String refNo, String refundNumber, BigDecimal amount, String suffix) {
        if (txId == null) throw ApiException.businessRule("NO_TRANSACTION", "This payment has no gateway transaction");
        String a = formatAmount(amount);
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("MerchantCode", props.merchantCode());
        form.add("TransId", txId);
        form.add("CCTransId", txId);
        form.add("RefNo", refNo);
        if (refundNumber != null) form.add("RefundNo", refundNumber);
        form.add("Amount", a);
        form.add("Currency", "MYR");
        form.add("SignatureType", "SHA256");
        form.add("Signature", sha256(props.merchantKey() + props.merchantCode() + txId + digits(a) + "MYR"));
        try {
            String answer = http.post().uri(url).contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(String.class);
            String text = answer == null ? "" : answer;
            boolean ok = text.contains("00");
            if (!ok) throw ApiException.businessRule("GATEWAY_REFUSED", "iPay88 refused the request: " + text.trim());
            return new Result(txId + suffix, true, Map.of("refNo", refNo, "amount", a, "answer", text.trim()));
        } catch (RestClientException e) {
            log.warn("iPay88 merchant API {} failed for {}: {}", url, refNo, e.toString());
            throw ApiException.unavailable("iPay88");
        }
    }

    private static Result sandbox(String kind, BigDecimal amount) {
        String ref = "SBX-" + kind + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        return new Result(ref, true, Map.of("sandbox", true, "reference", ref, "amount", formatAmount(amount)));
    }

    public static String formatAmount(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String digits(String amount) {
        return amount.replace(".", "").replace(",", "");
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    public static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
