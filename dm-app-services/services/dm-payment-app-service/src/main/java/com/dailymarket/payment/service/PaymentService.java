package com.dailymarket.payment.service;

import com.dailymarket.payment.client.CustomerClient;
import com.dailymarket.payment.client.OrderClient;
import com.dailymarket.payment.client.OrderView;
import com.dailymarket.payment.config.Ipay88Properties;
import com.dailymarket.payment.domain.GatewayMessageType;
import com.dailymarket.payment.domain.IntentStatus;
import com.dailymarket.payment.domain.PaymentIntent;
import com.dailymarket.payment.domain.PaymentMethod;
import com.dailymarket.payment.domain.PaymentProvider;
import com.dailymarket.payment.domain.PaymentSettings;
import com.dailymarket.payment.domain.ReferenceType;
import com.dailymarket.payment.domain.TransactionType;
import com.dailymarket.payment.dto.PaymentDtos.Cod;
import com.dailymarket.payment.dto.PaymentDtos.EWallet;
import com.dailymarket.payment.dto.PaymentDtos.PaymentMethodsResponse;
import com.dailymarket.payment.dto.PaymentDtos.PaymentResultRequest;
import com.dailymarket.payment.dto.PaymentDtos.PaymentResultResponse;
import com.dailymarket.payment.dto.PaymentDtos.PaymentState;
import com.dailymarket.payment.dto.PaymentDtos.SavedCard;
import com.dailymarket.payment.dto.PaymentDtos.StartPaymentRequest;
import com.dailymarket.payment.dto.PaymentDtos.StartPaymentResponse;
import com.dailymarket.payment.gateway.Ipay88Gateway;
import com.dailymarket.payment.gateway.PaymentGateway;
import com.dailymarket.payment.repository.PaymentIntentRepository;
import com.dailymarket.payment.repository.PaymentProviderRepository;
import com.dailymarket.payment.repository.PaymentSettingsRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.PaymentEvents.PaymentAuthorizedEvent;
import com.dailymarket.platform.events.PaymentEvents.PaymentFailedEvent;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.dailymarket.platform.security.CurrentUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * payments.methods, payments.start, payments.update and the iPay88 ResponseURL / BackendURL (mocks payments.ts).
 * A failed payment never cancels the order: it stays Unpaid and can be retried, with the same or another method.
 */
@Service
public class PaymentService {

    public static final String FAILED_MESSAGE = "Payment was not completed.";
    public static final String PENDING_MESSAGE = "We're still confirming your payment with the bank. If you were charged, it will show on your order shortly.";
    private static final List<String> CARD_BRANDS = List.of("Visa", "Mastercard", "Amex");
    private static final Set<String> PAID_ORDER = Set.of("paid", "cod_collected", "partially_refunded", "refunded");

    private final PaymentIntentRepository intents;
    private final PaymentProviderRepository providers;
    private final PaymentSettingsRepository settingsRepo;
    private final OrderClient orders;
    private final CustomerClient customers;
    private final PaymentGateway gateway;
    private final MoneyMovements money;
    private final OutboxPublisher outbox;
    private final Ipay88Properties ipay88;
    private final Clock clock;

    public PaymentService(PaymentIntentRepository intents, PaymentProviderRepository providers, PaymentSettingsRepository settingsRepo,
                          OrderClient orders, CustomerClient customers, PaymentGateway gateway, MoneyMovements money,
                          OutboxPublisher outbox, Ipay88Properties ipay88, Clock clock) {
        this.intents = intents;
        this.providers = providers;
        this.settingsRepo = settingsRepo;
        this.orders = orders;
        this.customers = customers;
        this.gateway = gateway;
        this.money = money;
        this.outbox = outbox;
        this.ipay88 = ipay88;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- payments.methods

    @Transactional(readOnly = true)
    public PaymentMethodsResponse methods(BigDecimal total, String fulfilment, CurrentUser user) {
        List<PaymentProvider> all = providers.findByActiveTrueOrderByPaymentMethodAscSortOrderAsc();
        List<String> banks = all.stream().filter(p -> p.getPaymentMethod() == PaymentMethod.FPX).map(PaymentProvider::getName).toList();
        List<EWallet> wallets = all.stream().filter(p -> p.getPaymentMethod() == PaymentMethod.EWALLET)
                .map(p -> new EWallet(p.getCode(), p.getName())).toList();
        List<SavedCard> cards = user.isAuthenticated() && user.isCustomer() ? customers.cards() : List.of();
        return new PaymentMethodsResponse(banks, cards, CARD_BRANDS, wallets, cod(settings(), total, "pickup".equals(fulfilment)), "iPay88");
    }

    /** Prototype codAllowed(): not for Self Pickup; up to the COD limit. */
    static Cod cod(PaymentSettings s, BigDecimal total, boolean pickup) {
        BigDecimal max = s.getCodMaxAmount().setScale(2, RoundingMode.HALF_UP);
        if (!s.isCodEnabled()) return new Cod(false, max, "Not available");
        if (pickup) return new Cod(false, max, "Not for Self Pickup");
        if (total != null && total.compareTo(max) > 0) return new Cod(false, max, "Up to RM" + max.toPlainString() + " only");
        return new Cod(true, max, null);
    }

    // ---------------------------------------------------------------- payments.start

    @Transactional
    public StartPaymentResponse start(StartPaymentRequest req, CurrentUser user) {
        OrderView order = orders.getOrder(req.orderId());
        if (order.customerId() != null && !Objects.equals(order.customerId(), user.userId())) {
            throw ApiException.notFound("order", req.orderId());          // never reveal other people's orders
        }
        if ("canceled".equals(order.status())) throw ApiException.conflict("ORDER_CANCELED", "Order " + order.orderNumber() + " was canceled.");
        if (order.paymentStatus() != null && PAID_ORDER.contains(order.paymentStatus())) {
            throw ApiException.conflict("ALREADY_PAID", "Order " + order.orderNumber() + " is already paid.");
        }
        BigDecimal total = money(order.due());
        if (req.amount() != null && money(req.amount()).compareTo(total) != 0) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "AMOUNT_MISMATCH", "The amount doesn't match order " + order.orderNumber() + " (RM" + total + ").");
        }
        PaymentIntent intent = intents.lockByOrderNumber(order.orderNumber())
                .orElseGet(() -> new PaymentIntent(order.orderId(), order.orderNumber(), order.customerId()));
        if (intent.getId() != null && intent.isSettled() && intent.getStatus() != IntentStatus.COD_DUE) {
            throw ApiException.conflict("ALREADY_PAID", "Order " + order.orderNumber() + " is already paid.");
        }
        if (intent.getStatus() == IntentStatus.VOIDED) throw ApiException.conflict("ORDER_CANCELED", "Order " + order.orderNumber() + " was canceled.");

        Choice choice = req.method() != null ? chosen(req, user) : fromOrder(order);
        if (req.method() != null && (!choice.method().dbValue().equals(order.paymentMethod()) || !Objects.equals(choice.label(), order.paymentProvider()))) {
            if (choice.method() == PaymentMethod.COD) checkCod(total, order.pickup());
            orders.changePaymentMethod(order.orderNumber(), choice.method().dbValue(), choice.label());
        }
        PaymentSettings s = settings();
        intent.setPaymentMethod(choice.method());
        intent.setPaymentProviderId(choice.provider() == null ? null : choice.provider().getId());
        intent.setAmount(total);
        intent.setWeightHoldAmount(money(order.weightHold() == null ? BigDecimal.ZERO : order.weightHold()));
        intent.setExpiresAt(OffsetDateTime.now(clock).plusMinutes(s.getIntentTtlMinutes()));

        if (choice.method() == PaymentMethod.COD) {
            checkCod(total, order.pickup());
            boolean fresh = intent.getStatus() != IntentStatus.COD_DUE;
            intent.setStatus(IntentStatus.COD_DUE);
            intent.setGatewayTransactionId(null);
            intent = intents.save(intent);
            if (fresh) {
                outbox.publish("payment", intent.getOrderId(), EventTypes.PAYMENT_AUTHORIZED, new PaymentAuthorizedEvent(
                        intent.getOrderId(), intent.getOrderNumber(), intent.getId(), PaymentMethod.COD.dbValue(), total, Instant.now(clock)));
            }
            Map<String, Object> view = orders.view(order.orderNumber()).map(v -> overlay(v, "cod_due", null)).orElse(null);
            return new StartPaymentResponse(null, null, null, IntentStatus.COD_DUE.dbValue(), intent.getOrderNumber(), view);
        }

        // a new attempt (first one, a retry after a failure, or after switching away from COD)
        intent.setStatus(IntentStatus.REDIRECTED);
        intent.setGatewayTransactionId(null);
        intent = intents.save(intent);
        OrderView.Contact c = order.contact();
        PaymentGateway.Redirect redirect = gateway.redirect(new PaymentGateway.RedirectRequest(
                intent.getOrderNumber(), paymentId(intent.getPaymentMethod(), choice.provider()), intent.gatewayAmount(), "MYR",
                "DailyMarket order " + intent.getOrderNumber(), c == null ? null : c.fullName(), c == null ? null : c.email(),
                c == null ? null : c.phone()));
        money.log(intent, GatewayMessageType.REDIRECT, new LinkedHashMap<>(redirect.formFields()));
        return new StartPaymentResponse(redirect.url(), redirect.formFields(), "POST", null, null, null);
    }

    private void checkCod(BigDecimal total, boolean pickup) {
        Cod cod = cod(settings(), total, pickup);
        if (!cod.available()) {
            throw ApiException.businessRule("COD_LIMIT", pickup ? "Cash on delivery is not available for Self Pickup."
                    : "Cash on delivery is for delivery orders up to RM" + cod.max().stripTrailingZeros().toPlainString() + ".");
        }
    }

    // ---------------------------------------------------------------- payments.update (the storefront relays the result)

    @Transactional(noRollbackFor = ApiException.class)
    public PaymentResultResponse result(String orderNumber, PaymentResultRequest req) {
        PaymentIntent intent = intents.lockByOrderNumber(orderNumber).orElseThrow(PaymentService::noAttempt);
        if (intent.getPaymentMethod() == PaymentMethod.COD) {
            throw ApiException.conflict("COD_ORDER", "Cash-on-delivery orders are not paid online.");
        }
        if (intent.isSettled()) return response(intent, "paid", "Payment received.");   // replay (browser back / reload)
        if (intent.getStatus() == IntentStatus.CREATED) throw noAttempt();
        String status = req.paid() ? "1" : "0";
        String paymentId = req.paymentId() != null ? req.paymentId() : paymentId(intent);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("RefNo", intent.getOrderNumber());
        body.put("TransId", req.transactionId());
        body.put("PaymentId", paymentId);
        body.put("Amount", req.amount());
        body.put("Status", status);
        if (req.errDesc() != null) body.put("ErrDesc", req.errDesc());
        boolean valid = gateway.verifyResult(new PaymentGateway.ResultSignature(paymentId, intent.getOrderNumber(),
                intent.gatewayAmount(), "MYR", status, req.signature()));
        money.logInbound(intent, GatewayMessageType.CALLBACK, body, valid);   // kept even when refused (disputes)
        if (req.amount() != null && !req.amount().isBlank() && !Ipay88Gateway.formatAmount(intent.gatewayAmount()).equals(normaliseAmount(req.amount()))) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "AMOUNT_MISMATCH", "The paid amount doesn't match your order.");
        }
        if (!valid) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "SIGNATURE_INVALID",
                    "We couldn't verify the payment response. If you were charged, contact us with your order number.");
        }
        String outcome = apply(intent, req.paid(), req.transactionId(), req.errDesc());
        String message = switch (outcome) {
            case "paid" -> "Payment received.";
            case "pending" -> PENDING_MESSAGE;
            default -> req.errDesc() == null || req.errDesc().isBlank() ? FAILED_MESSAGE : req.errDesc();
        };
        return response(intent, outcome, message);
    }

    // ---------------------------------------------------------------- iPay88 BackendURL / ResponseURL

    /**
     * BackendPost: iPay88's server-to-server result (form fields). Verified like the browser result, idempotent,
     * answered "RECEIVEOK" (iPay88 retries until it gets that). Returns null when the post must be refused.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public String backendPost(Map<String, String> f) {
        String refNo = f.get("RefNo");
        Optional<PaymentIntent> found = refNo == null ? Optional.empty() : intents.lockByOrderNumber(refNo);
        if (found.isEmpty()) return null;
        PaymentIntent intent = found.get();
        String status = "1".equals(f.get("Status")) ? "1" : "0";
        BigDecimal amount;
        try {
            amount = new BigDecimal(normaliseAmount(f.getOrDefault("Amount", "")));
        } catch (NumberFormatException e) {
            return null;
        }
        boolean valid = gateway.verifyResult(new PaymentGateway.ResultSignature(f.get("PaymentId"), refNo, amount,
                f.getOrDefault("Currency", "MYR"), status, f.get("Signature")))
                && amount.compareTo(intent.gatewayAmount()) == 0;
        money.logInbound(intent, GatewayMessageType.BACKEND_POST, new LinkedHashMap<>(f), valid);
        if (!valid) return null;
        if (!intent.isSettled() && intent.getPaymentMethod() != PaymentMethod.COD) {
            apply(intent, "1".equals(status), f.get("TransId"), f.get("ErrDesc"));
        }
        return "RECEIVEOK";
    }

    /** ResponseURL: iPay88 POSTs the browser here; we send it on to the storefront's /payment/return page (303). */
    public String storefrontReturn(Map<String, String> f) {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("orderId", f.get("RefNo"));
        q.put("status", "1".equals(f.get("Status")) ? "1" : "0");
        q.put("transId", f.get("TransId"));
        q.put("paymentId", f.get("PaymentId"));
        q.put("amount", f.get("Amount"));
        q.put("signature", f.get("Signature"));
        q.put("errDesc", f.get("ErrDesc"));
        StringBuilder url = new StringBuilder(ipay88.storefrontReturnUrl());
        char sep = url.indexOf("?") >= 0 ? '&' : '?';
        for (Map.Entry<String, String> e : q.entrySet()) {
            if (e.getValue() == null || e.getValue().isBlank()) continue;
            url.append(sep).append(e.getKey()).append('=').append(URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8));
            sep = '&';
        }
        return url.toString();
    }

    /**
     * Records a verified gateway result. "paid" only after the requery confirms it ("00"); "pending" when the gateway
     * hasn't settled yet; otherwise the attempt failed and the order stays Unpaid (PAYMENT_FAILED, no cancellation).
     */
    String apply(PaymentIntent intent, boolean paid, String transactionId, String errDesc) {
        String txId = transactionId == null || transactionId.isBlank() ? null : transactionId.trim();
        if (txId != null && !txId.equals(intent.getGatewayTransactionId())) {
            intents.findByGatewayTransactionId(txId).filter(other -> !other.getId().equals(intent.getId())).ifPresent(other -> {
                throw ApiException.conflict("DUPLICATE_TRANSACTION", "This gateway transaction belongs to another order");
            });
        }
        if (paid) {
            PaymentGateway.Requery rq = gateway.requery(intent.getOrderNumber(), intent.gatewayAmount());
            money.logInbound(intent, GatewayMessageType.REQUERY, Map.of("answer", rq.answer()), rq.paid());
            if (rq.pending()) return "pending";
            if (rq.paid()) {
                intent.setGatewayTransactionId(txId);
                String ref = intent.getOrderNumber();
                money.record(intent, TransactionType.AUTHORIZE, intent.gatewayAmount(), ReferenceType.ORDER, ref, txId);
                if (intent.getPaymentMethod() == PaymentMethod.CARD) {
                    intent.setStatus(IntentStatus.AUTHORIZED);        // card: captured after packing (weight adjustments)
                } else {
                    money.record(intent, TransactionType.CAPTURE, intent.gatewayAmount(), ReferenceType.ORDER, ref, txId);
                    intent.setStatus(IntentStatus.PAID);              // FPX / e-wallet: money is taken immediately
                }
                intent.setPaidAt(OffsetDateTime.now(clock));
                intents.save(intent);
                outbox.publish("payment", intent.getOrderId(), EventTypes.PAYMENT_AUTHORIZED, new PaymentAuthorizedEvent(
                        intent.getOrderId(), intent.getOrderNumber(), intent.getId(), intent.getPaymentMethod().dbValue(),
                        intent.gatewayAmount(), Instant.now(clock)));
                return "paid";
            }
            errDesc = "The bank did not confirm the payment (" + rq.answer() + ")";
        }
        if (intent.getStatus() != IntentStatus.FAILED) {
            intent.setStatus(IntentStatus.FAILED);
            intents.save(intent);
            outbox.publish("payment", intent.getOrderId(), EventTypes.PAYMENT_FAILED, new PaymentFailedEvent(
                    intent.getOrderId(), intent.getOrderNumber(), intent.getPaymentMethod().dbValue(),
                    errDesc == null || errDesc.isBlank() ? "PAYMENT_DECLINED" : errDesc, Instant.now(clock)));
        }
        return "failed";
    }

    // ---------------------------------------------------------------- helpers

    private PaymentResultResponse response(PaymentIntent intent, String outcome, String message) {
        Map<String, Object> view = orders.view(intent.getOrderNumber()).map(v -> overlay(v, outcome, intent.getPaidAt())).orElse(null);
        String orderStatus = view != null && view.get("status") != null ? String.valueOf(view.get("status")) : "paid".equals(outcome) ? "confirmed" : "ordered";
        String label = view != null && view.get("payment") instanceof Map<?, ?> p && p.get("method") != null ? String.valueOf(p.get("method"))
                : methodLabel(intent);
        return new PaymentResultResponse(intent.getOrderNumber(), new PaymentState(outcome, label, intent.getPaidAt()), orderStatus, message, view);
    }

    /**
     * The order view as it will be once dm-order-app-service has applied this result (PAYMENT_AUTHORIZED / PAYMENT_FAILED
     * are processed asynchronously), so the storefront's confirmation shows the right state straight away.
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> overlay(Map<String, Object> view, String outcome, OffsetDateTime paidAt) {
        Map<String, Object> v = new HashMap<>(view);
        Map<String, Object> payment = v.get("payment") instanceof Map<?, ?> p ? new HashMap<>((Map<String, Object>) p) : new HashMap<>();
        switch (outcome) {
            case "paid" -> {
                payment.put("status", "paid");
                payment.put("paidAt", paidAt == null ? null : paidAt.toString());
                if ("ordered".equals(v.get("status"))) {
                    v.put("status", "confirmed");
                    v.put("statusLabel", "Confirmed");
                }
                if ("unpaid".equals(v.get("customerStatus"))) v.put("customerStatus", "processing");
            }
            case "failed" -> {
                payment.put("status", "failed");
                if ("ordered".equals(v.get("status"))) v.put("customerStatus", "unpaid");
            }
            case "pending" -> payment.put("status", "pending");
            case "cod_due" -> {
                payment.put("status", "cod_due");
                payment.put("method", "Cash on delivery");
                if ("unpaid".equals(v.get("customerStatus"))) v.put("customerStatus", "processing");
                v.put("paymentMethod", Map.of("type", "cod"));
            }
            default -> { }
        }
        v.put("payment", payment);
        return v;
    }

    /** method + provider row (FPX bank / e-wallet) + what dm-order-app-service stores as the provider label. */
    record Choice(PaymentMethod method, PaymentProvider provider, String label) {}

    private Choice chosen(StartPaymentRequest req, CurrentUser user) {
        return switch (req.method()) {
            case "fpx" -> {
                PaymentProvider p = req.bank() == null ? null : providers.findActiveByCodeOrName(req.bank().trim())
                        .filter(x -> x.getPaymentMethod() == PaymentMethod.FPX).orElse(null);
                if (p == null) throw ApiException.validation("bank", "Choose your bank.");
                yield new Choice(PaymentMethod.FPX, p, p.getName());
            }
            case "ewallet" -> {
                PaymentProvider p = req.wallet() == null ? null : providers.findActiveByCodeOrName(req.wallet().trim())
                        .filter(x -> x.getPaymentMethod() == PaymentMethod.EWALLET).orElse(null);
                if (p == null) throw ApiException.validation("wallet", "Choose an e-wallet.");
                yield new Choice(PaymentMethod.EWALLET, p, p.getCode());
            }
            case "card" -> {
                String label = "new";
                if (req.cardId() != null && !"new".equals(req.cardId()) && user.isAuthenticated()) {
                    label = customers.cards().stream().filter(c -> req.cardId().equals(c.id())).findFirst()
                            .map(c -> c.brand() + " •••• " + c.last4()).orElse("new");
                }
                yield new Choice(PaymentMethod.CARD, null, label);
            }
            case "cod" -> new Choice(PaymentMethod.COD, null, null);
            default -> throw ApiException.validation("method", "Choose a payment method.");
        };
    }

    /** The method chosen at checkout (dm-order-app-service stores the bank name / e-wallet code / card label). */
    private Choice fromOrder(OrderView order) {
        PaymentMethod m = order.paymentMethod() == null ? PaymentMethod.FPX : PaymentMethod.of(order.paymentMethod());
        String label = order.paymentProvider();
        PaymentProvider p = null;
        if ((m == PaymentMethod.FPX || m == PaymentMethod.EWALLET) && label != null) {
            p = providers.findActiveByCodeOrName(label).filter(x -> x.getPaymentMethod() == m).orElse(null);
        }
        if (m == PaymentMethod.FPX && p == null) throw ApiException.validation("bank", "Choose your bank.");
        if (m == PaymentMethod.EWALLET && p == null) throw ApiException.validation("wallet", "Choose an e-wallet.");
        return new Choice(m, p, label);
    }

    private String paymentId(PaymentIntent intent) {
        return paymentId(intent.getPaymentMethod(), intent.getPaymentProviderId() == null ? null
                : providers.findById(intent.getPaymentProviderId()).orElse(null));
    }

    private String paymentId(PaymentMethod method, PaymentProvider provider) {
        if (method == PaymentMethod.CARD) return ipay88.cardPaymentId();
        if (provider == null) return "";
        if (provider.getGatewayCode() != null && !provider.getGatewayCode().isBlank()) return provider.getGatewayCode();
        return Ipay88Gateway.DEFAULT_PAYMENT_IDS.getOrDefault(provider.getCode().toLowerCase(), "");
    }

    private String methodLabel(PaymentIntent intent) {
        return switch (intent.getPaymentMethod()) {
            case COD -> "Cash on delivery";
            case CARD -> "iPay88 · Credit / Debit Card";
            case EWALLET -> "iPay88 · e-wallet";
            case FPX -> "iPay88 · Online Banking (FPX)";
        };
    }

    private static ApiException noAttempt() {
        return ApiException.conflict("NO_PAYMENT_ATTEMPT", "No payment was started for this order. Please try again.");
    }

    private PaymentSettings settings() {
        return settingsRepo.findById(PaymentSettings.SINGLETON_ID)
                .orElseThrow(() -> new IllegalStateException("payment_settings row 1 is missing"));
    }

    /** "1,234.50" → "1234.50". */
    static String normaliseAmount(String a) {
        try {
            return new BigDecimal(a.replace(",", "").trim()).setScale(2, RoundingMode.HALF_UP).toPlainString();
        } catch (NumberFormatException e) {
            return a;
        }
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    /** Exposed for tests / tooling. */
    public static String formatAmount(BigDecimal amount) {
        return Ipay88Gateway.formatAmount(amount);
    }
}
