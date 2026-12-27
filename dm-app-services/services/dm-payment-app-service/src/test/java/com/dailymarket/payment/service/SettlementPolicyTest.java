package com.dailymarket.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dailymarket.payment.domain.PaymentTransaction;
import com.dailymarket.payment.domain.ReferenceType;
import com.dailymarket.payment.domain.TransactionType;
import com.dailymarket.platform.error.ApiException;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class SettlementPolicyTest {

    private static PaymentTransaction tx(TransactionType t, String amount) {
        return new PaymentTransaction(1L, t, new BigDecimal(amount), ReferenceType.ORDER, "DM-1", null);
    }

    private static BigDecimal m(String v) {
        return new BigDecimal(v);
    }

    @Test
    void ledgerMatchesTheSampleCardPayment() {
        // DM-888801: authorize 78.92 → capture 72.62 → void 6.30
        Ledger l = Ledger.of(List.of(tx(TransactionType.AUTHORIZE, "78.92"), tx(TransactionType.CAPTURE, "72.62"), tx(TransactionType.VOID, "6.30")));
        assertThat(l.remainingAuthorization()).isEqualByComparingTo("0");
        assertThat(l.refundable()).isEqualByComparingTo("72.62");
    }

    @Test
    void cancelAuthorizedCardVoidsEverythingAndRefundsNothing() {
        Ledger l = Ledger.of(List.of(tx(TransactionType.AUTHORIZE, "78.92")));
        SettlementPolicy.Plan p = SettlementPolicy.onCancel(l);
        assertThat(p.voidAmount()).isEqualByComparingTo("78.92");
        assertThat(p.refund()).isEqualByComparingTo("0");
    }

    @Test
    void cancelCapturedPaymentRefundsWhatIsLeft() {
        Ledger l = Ledger.of(List.of(tx(TransactionType.AUTHORIZE, "61.40"), tx(TransactionType.CAPTURE, "61.40"), tx(TransactionType.REFUND, "4.00")));
        SettlementPolicy.Plan p = SettlementPolicy.onCancel(l);
        assertThat(p.voidAmount()).isEqualByComparingTo("0");
        assertThat(p.refund()).isEqualByComparingTo("57.40");
    }

    @Test
    void cancelWithNothingAuthorizedIsEmpty() {
        assertThat(SettlementPolicy.onCancel(Ledger.EMPTY).isEmpty()).isTrue();
    }

    @Test
    void adjustAuthorizedCardCapturesFinalAndVoidsTheRestOfTheHold() {
        Ledger l = Ledger.of(List.of(tx(TransactionType.AUTHORIZE, "78.92")));
        SettlementPolicy.Plan p = SettlementPolicy.onAdjust(l, m("72.62"));
        assertThat(p.capture()).isEqualByComparingTo("72.62");
        assertThat(p.voidAmount()).isEqualByComparingTo("6.30");
        assertThat(p.refund()).isEqualByComparingTo("0");
        assertThat(p.shortfall()).isEqualByComparingTo("0");
    }

    @Test
    void adjustAboveTheHoldCapturesWhatItCanAndReportsTheShortfall() {
        Ledger l = Ledger.of(List.of(tx(TransactionType.AUTHORIZE, "78.92")));
        SettlementPolicy.Plan p = SettlementPolicy.onAdjust(l, m("80.00"));
        assertThat(p.capture()).isEqualByComparingTo("78.92");
        assertThat(p.voidAmount()).isEqualByComparingTo("0");
        assertThat(p.shortfall()).isEqualByComparingTo("1.08");
    }

    @Test
    void adjustCapturedPaymentDownRefundsTheDifference() {
        Ledger l = Ledger.of(List.of(tx(TransactionType.AUTHORIZE, "61.40"), tx(TransactionType.CAPTURE, "61.40")));
        SettlementPolicy.Plan p = SettlementPolicy.onAdjust(l, m("57.40"));
        assertThat(p.refund()).isEqualByComparingTo("4.00");
        assertThat(p.capture()).isEqualByComparingTo("0");
    }

    @Test
    void adjustCapturedPaymentUpWithoutHoldIsAShortfall() {
        Ledger l = Ledger.of(List.of(tx(TransactionType.AUTHORIZE, "61.40"), tx(TransactionType.CAPTURE, "61.40")));
        SettlementPolicy.Plan p = SettlementPolicy.onAdjust(l, m("62.00"));
        assertThat(p.capture()).isEqualByComparingTo("0");
        assertThat(p.shortfall()).isEqualByComparingTo("0.60");
    }

    @Test
    void refundIsLimitedToCollectedMinusRefunded() {
        Ledger l = Ledger.of(List.of(tx(TransactionType.AUTHORIZE, "61.40"), tx(TransactionType.CAPTURE, "61.40"), tx(TransactionType.REFUND, "16.00")));
        assertThat(SettlementPolicy.checkRefund(l, m("45.40"))).isEqualByComparingTo("45.40");
        assertThatThrownBy(() -> SettlementPolicy.checkRefund(l, m("45.41")))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).reason()).isEqualTo("OVER_REFUND"));
        assertThatThrownBy(() -> SettlementPolicy.checkRefund(l, m("0")))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void codCollectCountsAsCollected() {
        Ledger l = Ledger.of(List.of(tx(TransactionType.COD_COLLECT, "39.69")));
        assertThat(l.refundable()).isEqualByComparingTo("39.69");
    }
}
