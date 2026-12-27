package com.dailymarket.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.dailymarket.order.config.OrderProperties;
import com.dailymarket.order.domain.Order;
import com.dailymarket.order.domain.OrderStatus;
import com.dailymarket.order.domain.PaymentMethod;
import com.dailymarket.order.domain.PaymentStatus;
import com.dailymarket.order.dto.CheckoutDtos.ContactInput;
import com.dailymarket.order.dto.CheckoutDtos.EinvoiceInput;
import com.dailymarket.order.dto.CheckoutDtos.FulfilmentInput;
import com.dailymarket.order.dto.OrderDtos.CustomerOrderStats;
import com.dailymarket.order.repository.OrderRepository;
import com.dailymarket.platform.error.ApiException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Labels, form rules, report helpers and the internal customer statistics. */
class OrderRulesTest {

    @Test
    void statusLabelsMatchThePrototype() {
        assertThat(StatusLabels.label(OrderStatus.ORDERED, false)).isEqualTo("Order placed");
        assertThat(StatusLabels.label(OrderStatus.IN_TRANSIT, true)).isEqualTo("Ready for pickup");
        assertThat(StatusLabels.label(OrderStatus.DELIVERED, true)).isEqualTo("Collected");
        assertThat(StatusLabels.adminLabel(OrderStatus.ORDERED, false)).isEqualTo("Ordered");
        assertThat(StatusLabels.adminLabel(OrderStatus.IN_TRANSIT, false)).isEqualTo("Out for delivery");
    }

    @Test
    void paymentLabelsAndTracking() {
        assertThat(OrderLabels.payment(PaymentMethod.FPX, "Maybank2u")).isEqualTo("iPay88 · Online Banking (FPX) · Maybank2u");
        assertThat(OrderLabels.payment(PaymentMethod.EWALLET, "tng")).isEqualTo("iPay88 · Touch 'n Go eWallet");
        assertThat(OrderLabels.payment(PaymentMethod.CARD, "Visa •••• 4242")).isEqualTo("iPay88 · Credit / Debit Card (Visa •••• 4242)");
        assertThat(OrderLabels.payment(PaymentMethod.COD, null)).isEqualTo("Cash on delivery");
        assertThat(OrderLabels.trackingNumber("DM-888801")).isEqualTo("DMX00888801");
        assertThat(OrderLabels.collectionCode("DM-888801")).hasSize(6);
    }

    @Test
    void customerStatusOfAnOrder() {
        Order o = new Order();
        o.setStatus(OrderStatus.ORDERED);
        o.setPaymentMethod(PaymentMethod.FPX);
        o.setPaymentStatus(PaymentStatus.FAILED);
        assertThat(OrderViewAssembler.customerStatus(o)).isEqualTo("unpaid");
        o.setPaymentMethod(PaymentMethod.COD);
        o.setPaymentStatus(PaymentStatus.COD_DUE);
        assertThat(OrderViewAssembler.customerStatus(o)).isEqualTo("processing");
        assertThat(OrderViewAssembler.paymentStatus(PaymentStatus.COD_COLLECTED)).isEqualTo("paid");
    }

    @Test
    void pickupFieldsAndEinvoiceRules() {
        FulfilmentInput pickup = new FulfilmentInput("pickup", "pickup", null, null, null, null, null, null, null);
        assertThat(CheckoutValidator.fields(pickup, new ContactInput("A", "a@b.my", "012-345 6789"), false))
                .containsOnlyKeys("pickup.storeId", "pickup.date", "pickup.slot");
        assertThat(CheckoutValidator.einvoice(new EinvoiceInput("Aina", "X1", null, "bad", null, null)))
                .containsEntry("einvoice.tin", "Tax ID (TIN) looks wrong (e.g. C1234567890 or IG12345678901).")
                .containsEntry("einvoice.email", "E-invoice e-mail is not valid.");
        assertThat(CheckoutValidator.einvoice(new EinvoiceInput("Aina", "IG12345678901", null, "a@b.my", null, null))).isEmpty();
    }

    @Test
    void laggingThresholdsAre2_12_6_8() {
        OrderProperties p = new OrderProperties(null, null, 1, 15, null, null);
        assertThat(p.laggingHoursFor("ordered")).isEqualTo(2.0);
        assertThat(p.laggingHoursFor("confirmed")).isEqualTo(12.0);
        assertThat(p.laggingHoursFor("packed")).isEqualTo(6.0);
        assertThat(p.laggingHoursFor("in_transit")).isEqualTo(8.0);
        assertThat(p.laggingHoursFor("delivered")).isNull();
    }

    @Test
    void csvNumbersAndCells() {
        assertThat(ReportService.num(new BigDecimal("12.50"))).isEqualTo("12.5");
        assertThat(ReportService.num(new BigDecimal("0.00"))).isEqualTo("0");
        assertThat(ReportService.csv("=SUM(A1)")).isEqualTo("\"'=SUM(A1)\"");
        assertThat(ReportService.csvRow(List.of("DM-1", "Tan, Mei", 3))).isEqualTo("DM-1,\"Tan, Mei\",3\n");
        assertThat(ReportService.days("30")).isEqualTo(30);
        assertThatThrownBy(() -> ReportService.days("0")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> ReportService.days("abc")).isInstanceOf(ApiException.class);
    }

    @Test
    void customerStatsFillMissingCustomersWithZeros() {
        OrderRepository orders = mock(OrderRepository.class);
        OffsetDateTime last = OffsetDateTime.parse("2026-11-20T10:00:00+08:00");
        when(orders.statsByCustomer(List.of(1L, 2L))).thenReturn(List.<Object[]>of(new Object[] {1L, 3L, new BigDecimal("120.5"), last}));
        OrderService service = new OrderService(orders, null, null, null, null, null, null, null, null, null, null);

        List<CustomerOrderStats> stats = service.customerStats(List.of(1L, 2L, 1L));

        assertThat(stats).containsExactly(new CustomerOrderStats(1L, 3, new BigDecimal("120.50"), last),
                new CustomerOrderStats(2L, 0, new BigDecimal("0.00"), null));
        assertThat(service.customerStats(List.of())).isEmpty();
    }

    @Test
    void feeVerdictsForPickup() {
        assertThatThrownBy(() -> CheckoutService.checkFee(new com.dailymarket.order.client.DeliveryClient.FeeResponse(null, null, false, false, null,
                "PICKUP_STORE_UNKNOWN"), "pickup", "pickup", null))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fields()).isEqualTo(Map.of("pickup.storeId", "Choose a pick-up store.")));
        assertThatThrownBy(() -> CheckoutService.checkFee(new com.dailymarket.order.client.DeliveryClient.FeeResponse(null, null, false, false, null,
                "METHOD_UNAVAILABLE"), "pickup", "pickup", null))
                .hasMessage("Self Pickup is not available right now.");
    }
}
