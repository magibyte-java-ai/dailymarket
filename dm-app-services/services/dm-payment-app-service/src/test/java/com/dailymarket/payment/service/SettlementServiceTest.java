package com.dailymarket.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SettlementServiceTest {

    @Mock PaymentIntentRepository intents;
    @Mock MoneyMovements money;
    @InjectMocks SettlementService service;

    private PaymentIntent intent(PaymentMethod method, IntentStatus status, String amount) {
        PaymentIntent i = new PaymentIntent(10L, "DM-900001", 1L);
        i.setPaymentMethod(method);
        i.setStatus(status);
        i.setAmount(new BigDecimal(amount));
        return i;
    }

    private static Ledger ledger(String auth, String collected, String refunded, String voided) {
        return new Ledger(new BigDecimal(auth), new BigDecimal(collected), new BigDecimal(refunded), new BigDecimal(voided));
    }

    private static OrderCanceledEvent canceled() {
        return new OrderCanceledEvent(10L, "DM-900001", 1L, "OUT_OF_STOCK", "card", 0, BigDecimal.ZERO, null, Instant.now());
    }

    @Test
    void cancelOfAuthorizedCardVoidsTheHold() {
        PaymentIntent i = intent(PaymentMethod.CARD, IntentStatus.AUTHORIZED, "50.00");
        when(intents.lockByOrderId(10L)).thenReturn(Optional.of(i));
        when(money.ledger(i)).thenReturn(ledger("54.50", "0", "0", "0"));

        service.onOrderCanceled(canceled());

        verify(money).voidAuthorization(eq(i), eq(new BigDecimal("54.50")), eq(ReferenceType.CANCELLATION), eq("DM-900001"));
        verify(money, never()).refund(any(), any(), any(), anyString(), any(), anyString(), any());
        assertThat(i.getStatus()).isEqualTo(IntentStatus.VOIDED);
    }

    @Test
    void cancelOfCapturedFpxRefundsToOriginal() {
        PaymentIntent i = intent(PaymentMethod.FPX, IntentStatus.PAID, "61.40");
        when(intents.lockByOrderId(10L)).thenReturn(Optional.of(i));
        when(money.ledger(i)).thenReturn(ledger("61.40", "61.40", "0", "0"));

        service.onOrderCanceled(canceled());

        verify(money).refund(eq(i), eq(new BigDecimal("61.40")), eq(RefundDestination.ORIGINAL), anyString(),
                eq(ReferenceType.CANCELLATION), eq("DM-900001"), eq(null));
    }

    @Test
    void cancelWithoutPaymentDoesNothing() {
        when(intents.lockByOrderId(10L)).thenReturn(Optional.empty());
        service.onOrderCanceled(canceled());
        verify(money, never()).ledger(any());
    }

    @Test
    void adjustCodOnlyChangesTheAmountToCollect() {
        PaymentIntent i = intent(PaymentMethod.COD, IntentStatus.COD_DUE, "39.69");
        when(intents.lockByOrderId(10L)).thenReturn(Optional.of(i));

        service.onOrderAdjusted(new OrderAdjustedEvent(10L, "DM-900001", 1L, "cod", new BigDecimal("39.69"),
                new BigDecimal("37.10"), new BigDecimal("-2.59"), "cod_amount", Instant.now()), "evt-1");

        assertThat(i.getAmount()).isEqualByComparingTo("37.10");
        verify(money, never()).capture(any(), any(), any(), any());
    }

    @Test
    void adjustAuthorizedCardCapturesAndVoids() {
        PaymentIntent i = intent(PaymentMethod.CARD, IntentStatus.AUTHORIZED, "74.42");
        when(intents.lockByOrderId(10L)).thenReturn(Optional.of(i));
        when(money.ledger(i)).thenReturn(ledger("78.92", "0", "0", "0"));

        service.onOrderAdjusted(new OrderAdjustedEvent(10L, "DM-900001", 1L, "card", new BigDecimal("74.42"),
                new BigDecimal("72.62"), new BigDecimal("-1.80"), "none", Instant.now()), "evt-2");

        verify(money).capture(i, new BigDecimal("72.62"), ReferenceType.ORDER, "DM-900001");
        verify(money).voidAuthorization(i, new BigDecimal("6.30"), ReferenceType.ORDER, "DM-900001");
        assertThat(i.getStatus()).isEqualTo(IntentStatus.PAID);
    }

    @Test
    void claimOverRefundableIsRefused() {
        PaymentIntent i = intent(PaymentMethod.FPX, IntentStatus.PARTIALLY_REFUNDED, "61.40");
        when(intents.lockByOrderId(10L)).thenReturn(Optional.of(i));
        when(money.ledger(i)).thenReturn(ledger("61.40", "61.40", "60.00", "0"));

        assertThatThrownBy(() -> service.onClaimResolved(new ClaimResolvedEvent(1L, "CLM-1", 10L, 1L, "approve",
                new BigDecimal("5.00"), "original", null, Instant.now())))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void walletClaimIsLeftToLoyalty() {
        service.onClaimResolved(new ClaimResolvedEvent(1L, "CLM-1", 10L, 1L, "approve", new BigDecimal("5.00"), "wallet", null, Instant.now()));
        verify(intents, never()).lockByOrderId(any());
    }
}
