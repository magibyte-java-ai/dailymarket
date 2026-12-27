package com.dailymarket.payment.service;

import com.dailymarket.payment.domain.GatewayDirection;
import com.dailymarket.payment.domain.GatewayMessage;
import com.dailymarket.payment.domain.GatewayMessageType;
import com.dailymarket.payment.domain.IntentStatus;
import com.dailymarket.payment.domain.PaymentIntent;
import com.dailymarket.payment.domain.PaymentMethod;
import com.dailymarket.payment.domain.PaymentTransaction;
import com.dailymarket.payment.domain.ReferenceType;
import com.dailymarket.payment.domain.Refund;
import com.dailymarket.payment.domain.RefundDestination;
import com.dailymarket.payment.domain.TransactionType;
import com.dailymarket.payment.gateway.PaymentGateway;
import com.dailymarket.payment.repository.GatewayMessageRepository;
import com.dailymarket.payment.repository.PaymentTransactionRepository;
import com.dailymarket.payment.repository.RefundRepository;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.PaymentEvents.RefundCompletedEvent;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Low-level money operations shared by the API and the event consumers. Each one writes the ledger row first (so the
 * DB trigger can refuse it before the gateway is called), then calls the gateway, logs the gateway message and
 * publishes events through the outbox. Every operation is idempotent on its ledger reference.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class MoneyMovements {

    private static final DateTimeFormatter REFUND_NO = DateTimeFormatter.ofPattern("yyMMddHHmmss");

    private final PaymentTransactionRepository transactions;
    private final RefundRepository refunds;
    private final GatewayMessageRepository messages;
    private final PaymentGateway gateway;
    private final OutboxPublisher outbox;

    public MoneyMovements(PaymentTransactionRepository transactions, RefundRepository refunds, GatewayMessageRepository messages,
                          PaymentGateway gateway, OutboxPublisher outbox) {
        this.transactions = transactions;
        this.refunds = refunds;
        this.messages = messages;
        this.gateway = gateway;
        this.outbox = outbox;
    }

    public Ledger ledger(PaymentIntent intent) {
        return Ledger.of(transactions.findByPaymentIntentIdOrderByIdAsc(intent.getId()));
    }

    /** Appends a ledger row unless the same (type, reference) exists. @return false if it already existed. */
    public boolean record(PaymentIntent intent, TransactionType type, BigDecimal amount, ReferenceType refType, String refId, String gatewayRef) {
        if (amount == null || amount.signum() <= 0) return false;
        if (transactions.existsByPaymentIntentIdAndTransactionTypeAndReferenceTypeAndReferenceId(intent.getId(), type, refType, refId)) {
            return false;
        }
        transactions.saveAndFlush(new PaymentTransaction(intent.getId(), type, Ledger.money(amount), refType, refId, gatewayRef));
        return true;
    }

    public void capture(PaymentIntent intent, BigDecimal amount, ReferenceType refType, String refId) {
        if (amount.signum() <= 0 || exists(intent, TransactionType.CAPTURE, refType, refId)) return;
        PaymentGateway.Result r = gateway.capture(intent.getGatewayTransactionId(), intent.getOrderNumber(), amount);
        record(intent, TransactionType.CAPTURE, amount, refType, refId, r.reference());
        log(intent, GatewayMessageType.BACKEND_POST, Map.of("action", "capture", "amount", amount, "result", r.raw()));
    }

    public void voidAuthorization(PaymentIntent intent, BigDecimal amount, ReferenceType refType, String refId) {
        if (amount.signum() <= 0 || exists(intent, TransactionType.VOID, refType, refId)) return;
        PaymentGateway.Result r = gateway.voidAuthorization(intent.getGatewayTransactionId(), intent.getOrderNumber(), amount);
        record(intent, TransactionType.VOID, amount, refType, refId, r.reference());
        log(intent, GatewayMessageType.BACKEND_POST, Map.of("action", "void", "amount", amount, "result", r.raw()));
    }

    /**
     * Refund row + ledger row (+ gateway call for destination original). Idempotent per (refType, refId).
     * Publishes RefundCompletedEvent when the refund completes.
     */
    public Refund refund(PaymentIntent intent, BigDecimal amount, RefundDestination to, String reason,
                         ReferenceType refType, String refId, Long staffId) {
        var existing = refType == ReferenceType.MANUAL ? java.util.Optional.<Refund>empty()
                : refunds.findByReferenceTypeAndReferenceId(refType, refId);
        if (existing.isPresent()) return existing.get();

        String number = refundNumber();
        String ledgerRef = refType == ReferenceType.MANUAL ? number : refId;
        Refund refund = refunds.saveAndFlush(new Refund(number, intent.getId(), Ledger.money(amount), to, reason, refType,
                refType == ReferenceType.MANUAL ? number : refId, staffId));
        Ledger l = ledger(intent);
        BigDecimal a = Ledger.money(amount);
        if (a.compareTo(l.refundable()) <= 0) {
            // ledger first: the trigger refuses OVER_REFUND before any money moves
            transactions.saveAndFlush(new PaymentTransaction(intent.getId(), TransactionType.REFUND, a, refType, ledgerRef, null));
        } else if (to == RefundDestination.WALLET) {
            log(intent, GatewayMessageType.REFUND, Map.of("refundNo", number, "amount", a, "note", "store credit beyond what was collected"));
        } else if (intent.getPaymentMethod() == PaymentMethod.CARD && l.refundable().signum() == 0
                && a.compareTo(l.remainingAuthorization()) <= 0) {
            // card not captured yet: give the money back by releasing that much of the authorisation
            voidAuthorization(intent, a, refType, ledgerRef);
            refund.complete("VOID-" + number);
            refunds.save(refund);
            publishCompleted(intent, refund, to, reason);
            return refund;
        } else {
            throw com.dailymarket.platform.error.ApiException.businessRule("OVER_REFUND",
                    "You can refund up to RM" + l.refundable().toPlainString() + ".");
        }

        if (to == RefundDestination.WALLET || intent.getPaymentMethod() == PaymentMethod.COD) {
            refund.complete(null);   // loyalty credits the wallet on RefundCompletedEvent; COD cash is returned in store/wallet
        } else {
            PaymentGateway.Result r = gateway.refund(intent.getGatewayTransactionId(), intent.getOrderNumber(), number, amount);
            log(intent, GatewayMessageType.REFUND, Map.of("refundNo", number, "amount", amount, "result", r.raw()));
            if (r.completed()) refund.complete(r.reference());
            else refund.setGatewayReference(r.reference());
        }
        refunds.save(refund);
        refreshRefundStatus(intent);
        if (refund.getCompletedAt() != null) publishCompleted(intent, refund, to, reason);
        return refund;
    }

    private void publishCompleted(PaymentIntent intent, Refund refund, RefundDestination to, String reason) {
        outbox.publish("payment", intent.getOrderId(), EventTypes.REFUND_COMPLETED, new RefundCompletedEvent(
                intent.getOrderId(), intent.getOrderNumber(), refund.getId(), intent.getCustomerId(), refund.getAmount(),
                to.dbValue(), reason, Instant.now()));
    }

    public void refreshRefundStatus(PaymentIntent intent) {
        Ledger l = ledger(intent);
        if (l.refunded().signum() > 0) {
            intent.setStatus(l.fullyRefunded() ? IntentStatus.REFUNDED : IntentStatus.PARTIALLY_REFUNDED);
        }
    }

    public void log(PaymentIntent intent, GatewayMessageType type, Map<String, Object> body) {
        messages.save(new GatewayMessage(intent.getId(), GatewayDirection.OUTBOUND, type, body, null));
    }

    public void logInbound(PaymentIntent intent, GatewayMessageType type, Map<String, Object> body, Boolean signatureValid) {
        messages.save(new GatewayMessage(intent.getId(), GatewayDirection.INBOUND, type, body, signatureValid));
    }

    private boolean exists(PaymentIntent intent, TransactionType type, ReferenceType refType, String refId) {
        return transactions.existsByPaymentIntentIdAndTransactionTypeAndReferenceTypeAndReferenceId(intent.getId(), type, refType, refId);
    }

    /** RF-&lt;yyMMddHHmmss&gt;&lt;3 random digits&gt; (matches ^RF-[0-9]+$; uniqueness enforced by the DB). */
    static String refundNumber() {
        return "RF-" + LocalDateTime.now(ZoneOffset.UTC).format(REFUND_NO) + String.format("%03d", ThreadLocalRandom.current().nextInt(1000));
    }
}
