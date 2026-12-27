package com.dailymarket.payment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.payment.client.CustomerClient;
import com.dailymarket.payment.client.OrderClient;
import com.dailymarket.payment.client.OrderView;
import com.dailymarket.payment.config.Ipay88Properties;
import com.dailymarket.payment.domain.IntentStatus;
import com.dailymarket.payment.domain.PaymentIntent;
import com.dailymarket.payment.domain.PaymentMethod;
import com.dailymarket.payment.domain.PaymentProvider;
import com.dailymarket.payment.domain.PaymentSettings;
import com.dailymarket.payment.dto.PaymentDtos.PaymentResultRequest;
import com.dailymarket.payment.dto.PaymentDtos.PaymentResultResponse;
import com.dailymarket.payment.dto.PaymentDtos.StartPaymentRequest;
import com.dailymarket.payment.dto.PaymentDtos.StartPaymentResponse;
import com.dailymarket.payment.gateway.Ipay88Gateway;
import com.dailymarket.payment.gateway.PaymentGateway;
import com.dailymarket.payment.repository.PaymentIntentRepository;
import com.dailymarket.payment.repository.PaymentProviderRepository;
import com.dailymarket.payment.repository.PaymentSettingsRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.dailymarket.platform.security.CurrentUser;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** payments.start / payments.update / iPay88 backend post with the order, gateway and ledger mocked. */
class PaymentServiceTest {

    private final PaymentIntentRepository intents = mock(PaymentIntentRepository.class);
    private final PaymentProviderRepository providers = mock(PaymentProviderRepository.class);
    private final PaymentSettingsRepository settings = mock(PaymentSettingsRepository.class);
    private final OrderClient orders = mock(OrderClient.class);
    private final CustomerClient customers = mock(CustomerClient.class);
    private final MoneyMovements money = mock(MoneyMovements.class);
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final PaymentGateway gateway = mock(PaymentGateway.class);
    private final Ipay88Properties ipay88 = new Ipay88Properties("M0000", "secret", null, null, null, true, null);
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-28T02:00:00Z"), ZoneOffset.UTC);
    private final PaymentService service = new PaymentService(intents, providers, settings, orders, customers, gateway, money,
            outbox, ipay88, clock);
    private final CurrentUser john = new CurrentUser(1L, null, "John", Set.of("CUSTOMER"), Set.of());

    private static <T> T instance(Class<T> type, Map<String, Object> fields) throws Exception {
        Constructor<T> c = type.getDeclaredConstructor();
        c.setAccessible(true);
        T t = c.newInstance();
        for (Map.Entry<String, Object> e : fields.entrySet()) {
            Field f = type.getDeclaredField(e.getKey());
            f.setAccessible(true);
            f.set(t, e.getValue());
        }
        return t;
    }

    private static OrderView order(String status, String method, String provider, String paymentStatus, String fulfilment) {
        return new OrderView(7L, null, "DM-12345678", 1L, status, null, method, new BigDecimal("53.00"), new BigDecimal("4.50"),
                null, new BigDecimal("53.00"), paymentStatus, provider, new OrderView.Contact("John", "j@x.my", "0102486720"),
                new OrderView.Fulfilment(fulfilment, "standard"));
    }

    @BeforeEach
    void setUp() throws Exception {
        when(settings.findById(PaymentSettings.SINGLETON_ID)).thenReturn(Optional.of(instance(PaymentSettings.class,
                Map.of("id", (short) 1, "codEnabled", true, "codMaxAmount", new BigDecimal("300.00"), "intentTtlMinutes", 15))));
        PaymentProvider maybank = instance(PaymentProvider.class, Map.of("id", 1L, "paymentMethod", PaymentMethod.FPX, "code", "maybank2u",
                "name", "Maybank2u", "active", true));
        PaymentProvider tng = instance(PaymentProvider.class, Map.of("id", 9L, "paymentMethod", PaymentMethod.EWALLET, "code", "tng",
                "name", "Touch 'n Go eWallet", "active", true));
        when(providers.findActiveByCodeOrName("Maybank2u")).thenReturn(Optional.of(maybank));
        when(providers.findActiveByCodeOrName("tng")).thenReturn(Optional.of(tng));
        when(intents.lockByOrderNumber("DM-12345678")).thenReturn(Optional.empty());
        when(intents.save(any())).thenAnswer(a -> a.getArgument(0));
        when(gateway.redirect(any())).thenReturn(new PaymentGateway.Redirect("https://sandbox.ipay88.com.my/epayment/entry.asp",
                Map.of("RefNo", "DM-12345678", "Amount", "53.00")));
        when(orders.view(any())).thenReturn(Optional.of(Map.of("id", "DM-12345678", "status", "ordered", "customerStatus", "unpaid",
                "payment", Map.of("status", "unpaid", "method", "iPay88 · Online Banking (FPX) · Maybank2u"))));
    }

    @Test
    void startUsesTheOrdersMethodAndRedirectsWithAPost() {
        when(orders.getOrder("DM-12345678")).thenReturn(order("ordered", "fpx", "Maybank2u", "unpaid", "delivery"));

        StartPaymentResponse res = service.start(new StartPaymentRequest("DM-12345678", null, null, null, null, null), john);

        assertThat(res.url()).isEqualTo("https://sandbox.ipay88.com.my/epayment/entry.asp");
        assertThat(res.method()).isEqualTo("POST");
        assertThat(res.formFields()).containsEntry("RefNo", "DM-12345678");
        verify(gateway).redirect(org.mockito.ArgumentMatchers.argThat(r -> "6".equals(r.paymentId()) && r.amount().compareTo(new BigDecimal("53.00")) == 0
                && "John".equals(r.userName())));
        verify(orders, never()).changePaymentMethod(any(), any(), any());
    }

    @Test
    void anotherMethodIsRecordedOnTheOrderAndAFailedAttemptCanBeRetried() {
        when(orders.getOrder("DM-12345678")).thenReturn(order("ordered", "fpx", "Maybank2u", "failed", "delivery"));
        PaymentIntent failed = new PaymentIntent(7L, "DM-12345678", 1L);
        failed.setPaymentMethod(PaymentMethod.FPX);
        failed.setStatus(IntentStatus.FAILED);
        failed.setGatewayTransactionId("T-OLD");
        when(intents.lockByOrderNumber("DM-12345678")).thenReturn(Optional.of(failed));

        service.start(new StartPaymentRequest("DM-12345678", "ewallet", null, "tng", null, null), john);

        verify(orders).changePaymentMethod("DM-12345678", "ewallet", "tng");
        assertThat(failed.getStatus()).isEqualTo(IntentStatus.REDIRECTED);
        assertThat(failed.getPaymentMethod()).isEqualTo(PaymentMethod.EWALLET);
        assertThat(failed.getGatewayTransactionId()).isNull();
    }

    @Test
    void codIsDueWithoutTheGatewayButNotForPickup() {
        when(orders.getOrder("DM-12345678")).thenReturn(order("ordered", "fpx", "Maybank2u", "unpaid", "delivery"));
        StartPaymentResponse res = service.start(new StartPaymentRequest("DM-12345678", "cod", null, null, null, null), john);
        assertThat(res.status()).isEqualTo("cod_due");
        assertThat(res.orderId()).isEqualTo("DM-12345678");
        verify(outbox).publish(eq("payment"), eq(7L), eq(EventTypes.PAYMENT_AUTHORIZED), any());
        verify(gateway, never()).redirect(any());

        when(orders.getOrder("DM-12345678")).thenReturn(order("ordered", "fpx", "Maybank2u", "unpaid", "pickup"));
        assertThatThrownBy(() -> service.start(new StartPaymentRequest("DM-12345678", "cod", null, null, null, null), john))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.reason()).isEqualTo("COD_LIMIT"))
                .hasMessage("Cash on delivery is not available for Self Pickup.");
    }

    @Test
    void canceledPaidAndOtherPeoplesOrdersAreRefused() {
        when(orders.getOrder("DM-12345678")).thenReturn(order("canceled", "fpx", "Maybank2u", "unpaid", "delivery"));
        assertThatThrownBy(() -> service.start(new StartPaymentRequest("DM-12345678", null, null, null, null, null), john))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.reason()).isEqualTo("ORDER_CANCELED"));
        when(orders.getOrder("DM-12345678")).thenReturn(order("confirmed", "fpx", "Maybank2u", "paid", "delivery"));
        assertThatThrownBy(() -> service.start(new StartPaymentRequest("DM-12345678", null, null, null, null, null), john))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.reason()).isEqualTo("ALREADY_PAID"));
        CurrentUser mary = new CurrentUser(2L, null, "Mary", Set.of("CUSTOMER"), Set.of());
        when(orders.getOrder("DM-12345678")).thenReturn(order("ordered", "fpx", "Maybank2u", "unpaid", "delivery"));
        assertThatThrownBy(() -> service.start(new StartPaymentRequest("DM-12345678", null, null, null, null, null), mary))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code().status().value()).isEqualTo(404));
    }

    private PaymentIntent redirected() {
        PaymentIntent i = new PaymentIntent(7L, "DM-12345678", 1L);
        i.setPaymentMethod(PaymentMethod.FPX);
        i.setPaymentProviderId(1L);
        i.setAmount(new BigDecimal("53.00"));
        i.setStatus(IntentStatus.REDIRECTED);
        when(intents.lockByOrderNumber("DM-12345678")).thenReturn(Optional.of(i));
        when(intents.findByGatewayTransactionId(any())).thenReturn(Optional.empty());
        return i;
    }

    @Test
    void paidResultIsConfirmedByRequeryBeforeAnythingMoves() {
        PaymentIntent i = redirected();
        when(gateway.verifyResult(any())).thenReturn(true);
        when(gateway.requery("DM-12345678", new BigDecimal("53.00"))).thenReturn(new PaymentGateway.Requery(true, false, "00"));

        PaymentResultResponse res = service.result("DM-12345678", new PaymentResultRequest("paid", "T1", "sig", "6", "53.00", null));

        assertThat(res.payment().status()).isEqualTo("paid");
        assertThat(res.status()).isEqualTo("confirmed");
        assertThat(res.message()).isEqualTo("Payment received.");
        assertThat(i.getStatus()).isEqualTo(IntentStatus.PAID);
        assertThat(i.getGatewayTransactionId()).isEqualTo("T1");
        verify(outbox).publish(eq("payment"), eq(7L), eq(EventTypes.PAYMENT_AUTHORIZED), any());
        @SuppressWarnings("unchecked") Map<String, Object> view = (Map<String, Object>) res.order();
        assertThat(((Map<?, ?>) view.get("payment")).get("status")).isEqualTo("paid");
    }

    @Test
    void pendingRequeryDoesNotMarkThePaymentPaid() {
        PaymentIntent i = redirected();
        when(gateway.verifyResult(any())).thenReturn(true);
        when(gateway.requery(any(), any())).thenReturn(new PaymentGateway.Requery(false, true, "M88Admin"));

        PaymentResultResponse res = service.result("DM-12345678", new PaymentResultRequest("paid", "T1", "sig", "6", null, null));

        assertThat(res.payment().status()).isEqualTo("pending");
        assertThat(i.getStatus()).isEqualTo(IntentStatus.REDIRECTED);
        verify(outbox, never()).publish(any(), any(), any(), any());
    }

    @Test
    void failedResultKeepsTheOrderUnpaid() {
        PaymentIntent i = redirected();
        when(gateway.verifyResult(any())).thenReturn(true);

        PaymentResultResponse res = service.result("DM-12345678", new PaymentResultRequest("failed", null, "sig", "6", null, null));

        assertThat(res.payment().status()).isEqualTo("failed");
        assertThat(res.message()).isEqualTo("Payment was not completed.");
        assertThat(res.status()).isEqualTo("ordered");
        assertThat(i.getStatus()).isEqualTo(IntentStatus.FAILED);
        verify(outbox).publish(eq("payment"), eq(7L), eq(EventTypes.PAYMENT_FAILED), any());
    }

    @Test
    void badSignatureAmountOrNoAttemptAreRefused() {
        redirected();
        when(gateway.verifyResult(any())).thenReturn(false);
        assertThatThrownBy(() -> service.result("DM-12345678", new PaymentResultRequest("paid", "T1", "bad", "6", null, null)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.reason()).isEqualTo("SIGNATURE_INVALID"));
        when(gateway.verifyResult(any())).thenReturn(true);
        assertThatThrownBy(() -> service.result("DM-12345678", new PaymentResultRequest("paid", "T1", "sig", "6", "1.00", null)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.reason()).isEqualTo("AMOUNT_MISMATCH"));
        when(intents.lockByOrderNumber("DM-12345678")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.result("DM-12345678", new PaymentResultRequest("paid", "T1", "sig", "6", null, null)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.reason()).isEqualTo("NO_PAYMENT_ATTEMPT"));
        verify(money, never()).record(any(), any(), any(), any(), any(), any());
    }

    @Test
    void backendPostIsVerifiedAndIdempotent() {
        PaymentIntent i = redirected();
        when(gateway.verifyResult(any())).thenReturn(true);
        when(gateway.requery(any(), any())).thenReturn(new PaymentGateway.Requery(true, false, "00"));
        Map<String, String> form = Map.of("RefNo", "DM-12345678", "Status", "1", "Amount", "53.00", "PaymentId", "6",
                "TransId", "T9", "Signature", "sig");

        assertThat(service.backendPost(form)).isEqualTo("RECEIVEOK");
        assertThat(i.getStatus()).isEqualTo(IntentStatus.PAID);
        assertThat(service.backendPost(form)).isEqualTo("RECEIVEOK");                           // replay
        verify(outbox).publish(eq("payment"), eq(7L), eq(EventTypes.PAYMENT_AUTHORIZED), any());   // once

        when(gateway.verifyResult(any())).thenReturn(false);
        assertThat(service.backendPost(form)).isNull();
        assertThat(service.backendPost(Map.of("RefNo", "DM-12345678", "Status", "1", "Amount", "9.00", "Signature", "sig"))).isNull();
    }

    @Test
    void responseUrlBecomesAStorefrontGet() {
        String url = service.storefrontReturn(Map.of("RefNo", "DM-12345678", "Status", "0", "Signature", "abc", "ErrDesc", "Customer cancel"));
        assertThat(url).isEqualTo("https://www.dailymarket.com.my/payment/return?orderId=DM-12345678&status=0&signature=abc&errDesc=Customer+cancel");
    }

    @Test
    void refundLimitIsFinalTotalMinusEarlierRefunds() {
        assertThat(RefundService.maxRefund(new BigDecimal("51.20"), new BigDecimal("1.80"))).isEqualByComparingTo("49.40");
        assertThat(RefundService.maxRefund(new BigDecimal("10.00"), new BigDecimal("12.00"))).isEqualByComparingTo("0");
        assertThat(Ipay88Gateway.DEFAULT_PAYMENT_IDS).containsEntry("maybank2u", "6").containsEntry("tng", "538");
    }
}
