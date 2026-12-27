package com.dailymarket.payment.service;

import com.dailymarket.payment.domain.PaymentTransaction;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Totals of one payment's ledger (same rules as the trigger enforce_payment_limits and the payment_balances view).
 * collected = capture + cod_collect; refunded = refund + chargeback.
 */
public record Ledger(BigDecimal authorized, BigDecimal collected, BigDecimal refunded, BigDecimal voided) {

    public static final Ledger EMPTY = new Ledger(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

    public static Ledger of(List<PaymentTransaction> txns) {
        BigDecimal a = BigDecimal.ZERO, c = BigDecimal.ZERO, r = BigDecimal.ZERO, v = BigDecimal.ZERO;
        for (PaymentTransaction t : txns) {
            switch (t.getTransactionType()) {
                case AUTHORIZE -> a = a.add(t.getAmount());
                case CAPTURE, COD_COLLECT -> c = c.add(t.getAmount());
                case REFUND, CHARGEBACK -> r = r.add(t.getAmount());
                case VOID -> v = v.add(t.getAmount());
            }
        }
        return new Ledger(money(a), money(c), money(r), money(v));
    }

    /** Authorised but neither captured nor voided yet. */
    public BigDecimal remainingAuthorization() {
        return money(authorized.subtract(collected).subtract(voided).max(BigDecimal.ZERO));
    }

    /** Collected and not refunded yet (the most that can still be refunded). */
    public BigDecimal refundable() {
        return money(collected.subtract(refunded).max(BigDecimal.ZERO));
    }

    public boolean fullyRefunded() {
        return collected.signum() > 0 && refundable().signum() == 0;
    }

    static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
