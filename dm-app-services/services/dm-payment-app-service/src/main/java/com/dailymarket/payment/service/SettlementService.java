package com.dailymarket.payment.service;

import com.dailymarket.payment.domain.IntentStatus;
import com.dailymarket.payment.domain.PaymentIntent;
import com.dailymarket.payment.domain.PaymentMethod;
import com.dailymarket.payment.domain.ReferenceType;
import com.dailymarket.payment.domain.RefundDestination;
import com.dailymarket.payment.repository.PaymentIntentRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.CareEvents.ClaimResolvedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderAdjustedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderCanceledEvent;
import com.dailymarket.platform.events.OrderEvents.OrderDeliveredEvent;
import java.math.BigDecimal;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies order-side decisions to the money (called by the Kafka listeners inside their inbox transaction).
 * Each handler is idempotent with respect to state: ledger rows and refunds are unique per reference, so a replay
 * moves no money twice.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class SettlementService {

    private static final Logger log = LoggerFactory.getLogger(SettlementService.class);

    private final PaymentIntentRepository intents;
    private final MoneyMovements money;

    public SettlementService(PaymentIntentRepository intents, MoneyMovements money) {
        this.intents = intents;
        this.money = money;
    }

    /** ORDER_CANCELED: void what's still authorised, refund what was collected. */
    public void onOrderCanceled(OrderCanceledEvent e) {
        Optional<PaymentIntent> found = intents.lockByOrderId(e.orderId());
        if (found.isEmpty()) {
            log.info("Order {} canceled before any payment: nothing to release", e.orderNumber());
            return;
        }
        PaymentIntent intent = found.get();
        SettlementPolicy.Plan plan = SettlementPolicy.onCancel(money.ledger(intent));
        String ref = intent.getOrderNumber();
        money.voidAuthorization(intent, plan.voidAmount(), ReferenceType.CANCELLATION, ref);
        if (plan.refund().signum() > 0) {
            String reason = "Order canceled" + (e.reason() == null || e.reason().isBlank() ? "" : ": " + e.reason());
            money.refund(intent, plan.refund(), RefundDestination.ORIGINAL, reason, ReferenceType.CANCELLATION, ref, null);
        } else if (intent.getStatus() != IntentStatus.REFUNDED && intent.getStatus() != IntentStatus.PARTIALLY_REFUNDED) {
            intent.setStatus(IntentStatus.VOIDED);        // nothing was collected (pending, authorised or COD due)
        }
        intents.save(intent);
    }

    /** ORDER_ADJUSTED: capture the final amount and release the rest of the hold, or refund the difference; COD: new amount. */
    public void onOrderAdjusted(OrderAdjustedEvent e, String eventId) {
        Optional<PaymentIntent> found = intents.lockByOrderId(e.orderId());
        if (found.isEmpty()) {
            log.warn("Order {} adjusted but has no payment", e.orderNumber());
            return;
        }
        PaymentIntent intent = found.get();
        BigDecimal finalTotal = Ledger.money(e.finalTotal());
        if (intent.getPaymentMethod() == PaymentMethod.COD) {
            if (intent.getStatus() == IntentStatus.COD_DUE) {
                intent.setAmount(finalTotal);                 // the driver collects the final amount
                intents.save(intent);
            } else {
                log.warn("COD order {} adjusted after collection ({}): handle the difference manually", e.orderNumber(), intent.getStatus());
            }
            return;
        }
        if (!intent.isSettled()) {
            log.warn("Order {} adjusted but its payment is {}: ignored", e.orderNumber(), intent.getStatus());
            return;
        }
        SettlementPolicy.Plan plan = SettlementPolicy.onAdjust(money.ledger(intent), finalTotal);
        String ref = intent.getOrderNumber();
        money.capture(intent, plan.capture(), ReferenceType.ORDER, ref);
        money.voidAuthorization(intent, plan.voidAmount(), ReferenceType.ORDER, ref);
        if (plan.refund().signum() > 0) {
            money.refund(intent, plan.refund(), RefundDestination.ORIGINAL, "Weight / item adjustment", ReferenceType.ADJUSTMENT, eventId, null);
        } else if (intent.getStatus() == IntentStatus.AUTHORIZED && plan.capture().signum() > 0) {
            intent.setStatus(IntentStatus.PAID);
        }
        if (plan.shortfall().signum() > 0) {
            log.warn("Order {}: RM{} above the authorised amount can't be charged", e.orderNumber(), plan.shortfall());
        }
        intents.save(intent);
    }

    /**
     * ORDER_DELIVERED: a card / e-wallet order delivered without a packing adjustment still has its authorisation
     * open. Capture up to the final amount and void the remainder. Based on the ledger, so it is a no-op when
     * ORDER_ADJUSTED already settled it (and vice versa the later adjustment only refunds); COD is collected by
     * the driver and is never touched here.
     */
    public void onOrderDelivered(OrderDeliveredEvent e) {
        Optional<PaymentIntent> found = intents.lockByOrderId(e.orderId());
        if (found.isEmpty()) {
            log.warn("Order {} delivered but has no payment", e.orderNumber());
            return;
        }
        PaymentIntent intent = found.get();
        if (intent.getPaymentMethod() == PaymentMethod.COD) {
            // the driver collected the (final) amount: it is now refundable like any other payment
            if (intent.getStatus() == IntentStatus.COD_DUE) {
                BigDecimal collected = Ledger.money(e.total() != null ? e.total() : intent.getAmount());
                money.record(intent, com.dailymarket.payment.domain.TransactionType.COD_COLLECT, collected,
                        ReferenceType.ORDER, intent.getOrderNumber(), null);
                intent.setStatus(IntentStatus.COD_COLLECTED);
                intent.setPaidAt(java.time.OffsetDateTime.now());
                intents.save(intent);
            }
            return;
        }
        if (!intent.isSettled()) return;
        SettlementPolicy.Plan plan = SettlementPolicy.onDelivered(money.ledger(intent), e.total());
        if (plan.isEmpty()) return;
        String ref = intent.getOrderNumber();
        money.capture(intent, plan.capture(), ReferenceType.ORDER, ref);
        money.voidAuthorization(intent, plan.voidAmount(), ReferenceType.ORDER, ref);
        if (intent.getStatus() == IntentStatus.AUTHORIZED && plan.capture().signum() > 0) {
            intent.setStatus(IntentStatus.PAID);
        }
        if (plan.shortfall().signum() > 0) {
            log.warn("Order {}: RM{} above the authorised amount can't be charged", e.orderNumber(), plan.shortfall());
        }
        intents.save(intent);
    }

    /** CLAIM_RESOLVED with settlement "original": refund the approved amount to the payment method. */
    public void onClaimResolved(ClaimResolvedEvent e) {
        if (!"original".equalsIgnoreCase(e.settlement()) || "reject".equalsIgnoreCase(e.decision())
                || e.amount() == null || e.amount().signum() <= 0) {
            return;
        }
        PaymentIntent intent = intents.lockByOrderId(e.orderId())
                .orElseThrow(() -> ApiException.notFound("payment for order", e.orderId()));
        BigDecimal amount = SettlementPolicy.checkRefund(money.ledger(intent), e.amount());
        money.refund(intent, amount, RefundDestination.ORIGINAL, "Problem report " + e.claimNumber(),
                ReferenceType.CLAIM, e.claimNumber(), null);
        intents.save(intent);
    }
}
