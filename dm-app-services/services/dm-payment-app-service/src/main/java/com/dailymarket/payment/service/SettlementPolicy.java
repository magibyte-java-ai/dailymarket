package com.dailymarket.payment.service;

import static com.dailymarket.payment.service.Ledger.money;

import com.dailymarket.platform.error.ApiException;
import java.math.BigDecimal;

/**
 * Pure money decisions (no I/O), so every rule is unit-tested:
 * <ul>
 *   <li><b>cancel</b>: void whatever is still authorised and refund whatever was collected;</li>
 *   <li><b>adjust</b> (final amount known after weighing / substitutions): if the customer already paid more than the
 *       final amount, refund the difference; otherwise capture what is missing from the remaining authorisation
 *       (the weight hold), and void the rest. What can't be captured is reported as a shortfall;</li>
 *   <li><b>refund</b> (admin, claim): never more than collected − refunded (OVER_REFUND, also enforced by the DB trigger).</li>
 * </ul>
 */
public final class SettlementPolicy {

    private SettlementPolicy() {}

    public record Plan(BigDecimal capture, BigDecimal voidAmount, BigDecimal refund, BigDecimal shortfall) {
        public boolean isEmpty() {
            return capture.signum() == 0 && voidAmount.signum() == 0 && refund.signum() == 0;
        }
    }

    public static Plan onCancel(Ledger l) {
        return new Plan(zero(), l.remainingAuthorization(), l.refundable(), zero());
    }

    public static Plan onAdjust(Ledger l, BigDecimal finalTotal) {
        BigDecimal target = money(finalTotal.max(BigDecimal.ZERO));
        BigDecimal paid = l.refundable();                  // collected − refunded
        BigDecimal remaining = l.remainingAuthorization();
        if (target.compareTo(paid) <= 0) {
            return new Plan(zero(), remaining, money(paid.subtract(target)), zero());
        }
        BigDecimal missing = target.subtract(paid);
        BigDecimal capture = missing.min(remaining);
        return new Plan(money(capture), money(remaining.subtract(capture)), zero(), money(missing.subtract(capture)));
    }

    /**
     * ORDER_DELIVERED: settle whatever authorisation is still open. Capture what is missing up to the final amount
     * (never what was already captured, so an earlier ORDER_ADJUSTED capture is not repeated) and void the rest.
     * Nothing open (already captured / voided by the adjustment) → empty plan. Refunds are never decided here.
     */
    public static Plan onDelivered(Ledger l, BigDecimal finalAmount) {
        BigDecimal remaining = l.remainingAuthorization();
        if (remaining.signum() == 0) return new Plan(zero(), zero(), zero(), zero());
        BigDecimal target = money(finalAmount == null ? BigDecimal.ZERO : finalAmount.max(BigDecimal.ZERO));
        BigDecimal missing = target.subtract(l.collected()).max(BigDecimal.ZERO);
        BigDecimal capture = missing.min(remaining);
        return new Plan(money(capture), money(remaining.subtract(capture)), zero(), money(missing.subtract(capture)));
    }

    /** Validates a refund request against the ledger. */
    public static BigDecimal checkRefund(Ledger l, BigDecimal amount) {
        BigDecimal a = money(amount);
        if (a.signum() <= 0) throw ApiException.validation("amount", "Refund at least RM0.01");
        if (a.compareTo(l.refundable()) > 0) {
            throw ApiException.businessRule("OVER_REFUND", "You can refund up to RM" + l.refundable().toPlainString() + ".");
        }
        return a;
    }

    private static BigDecimal zero() {
        return money(BigDecimal.ZERO);
    }
}
