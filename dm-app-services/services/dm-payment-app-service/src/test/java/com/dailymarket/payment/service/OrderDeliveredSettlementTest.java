package com.dailymarket.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.payment.domain.IntentStatus;
import com.dailymarket.payment.domain.PaymentIntent;
import com.dailymarket.payment.domain.PaymentMethod;
import com.dailymarket.payment.domain.ReferenceType;
import com.dailymarket.payment.repository.PaymentIntentRepository;
import com.dailymarket.platform.events.OrderEvents.OrderDeliveredEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** ORDER_DELIVERED captures an open authorisation once, whatever the order of ORDER_ADJUSTED / ORDER_DELIVERED. */
@ExtendWith(MockitoExtension.class)
class OrderDeliveredSettlementTest {

    @Mock PaymentIntentRepository intents;
    @Mock MoneyMovements money;
    @InjectMocks SettlementService service;

    private static BigDecimal m(String v) {
        return new BigDecimal(v);
    }

    private static Ledger ledger(String auth, String collected, String refunded, String voided) {
        return new Ledger(m(auth), m(collected), m(refunded), m(voided));
    }

    private PaymentIntent intent(PaymentMethod method, IntentStatus status) {
        PaymentIntent i = new PaymentIntent(10L, "DM-900001", 1L);
        i.setPaymentMethod(method);
        i.setStatus(status);
        i.setAmount(m("74.42"));
        when(intents.lockByOrderId(10L)).thenReturn(Optional.of(i));
        return i;
    }

    private static OrderDeliveredEvent delivered(String total) {
        return new OrderDeliveredEvent(10L, "DM-900001", 1L, m(total), 74, List.of(1L), Instant.now());
    }

    @Test
    void deliveredWithoutAdjustmentCapturesTheTotalAndVoidsTheHold() {
        PaymentIntent i = intent(PaymentMethod.CARD, IntentStatus.AUTHORIZED);
        when(money.ledger(i)).thenReturn(ledger("78.92", "0", "0", "0"));   // total 74.42 + hold 4.50

        service.onOrderDelivered(delivered("74.42"));

        verify(money).capture(i, m("74.42"), ReferenceType.ORDER, "DM-900001");
        verify(money).voidAuthorization(i, m("4.50"), ReferenceType.ORDER, "DM-900001");
        assertThat(i.getStatus()).isEqualTo(IntentStatus.PAID);
    }

    @Test
    void adjustedThenDeliveredDoesNotCaptureTwice() {
        PaymentIntent i = intent(PaymentMethod.CARD, IntentStatus.PAID);
        // ORDER_ADJUSTED already captured 72.62 and voided 6.30
        when(money.ledger(i)).thenReturn(ledger("78.92", "72.62", "0", "6.30"));

        service.onOrderDelivered(delivered("72.62"));

        verify(money, never()).capture(any(), any(), any(), any());
        verify(money, never()).voidAuthorization(any(), any(), any(), any());
        verify(intents, never()).save(any());
    }

    @Test
    void deliveredThenAdjustedOnlyRefundsTheDifference() {
        // after ORDER_DELIVERED: 74.42 captured, 4.50 voided; the late adjustment to 72.62 must not capture again
        SettlementPolicy.Plan plan = SettlementPolicy.onAdjust(ledger("78.92", "74.42", "0", "4.50"), m("72.62"));
        assertThat(plan.capture()).isEqualByComparingTo("0");
        assertThat(plan.voidAmount()).isEqualByComparingTo("0");
        assertThat(plan.refund()).isEqualByComparingTo("1.80");
    }

    @Test
    void ewalletAlreadyCapturedIsANoOp() {
        assertThat(SettlementPolicy.onDelivered(ledger("44.01", "44.01", "0", "0"), m("44.01")).isEmpty()).isTrue();
    }

    @Test
    void capturedPartlyThenDeliveredCapturesOnlyTheRest() {
        SettlementPolicy.Plan plan = SettlementPolicy.onDelivered(ledger("78.92", "50.00", "0", "0"), m("74.42"));
        assertThat(plan.capture()).isEqualByComparingTo("24.42");
        assertThat(plan.voidAmount()).isEqualByComparingTo("4.50");
    }

    @Test
    void codDeliveredRecordsTheCashCollected() {
        PaymentIntent i = intent(PaymentMethod.COD, IntentStatus.COD_DUE);

        service.onOrderDelivered(delivered("39.69"));

        verify(money).record(i, com.dailymarket.payment.domain.TransactionType.COD_COLLECT, m("39.69"), ReferenceType.ORDER, "DM-900001", null);
        verify(money, never()).capture(any(), any(), any(), any());
        assertThat(i.getStatus()).isEqualTo(IntentStatus.COD_COLLECTED);
        verify(intents).save(i);
    }
}
