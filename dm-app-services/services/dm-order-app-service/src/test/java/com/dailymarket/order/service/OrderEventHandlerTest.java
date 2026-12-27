package com.dailymarket.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.order.domain.Order;
import com.dailymarket.order.domain.OrderStatus;
import com.dailymarket.order.domain.PaymentMethod;
import com.dailymarket.order.domain.PaymentStatus;
import com.dailymarket.order.repository.CheckoutSagaRepository;
import com.dailymarket.order.repository.OrderFulfillmentRepository;
import com.dailymarket.order.repository.OrderItemRepository;
import com.dailymarket.order.repository.OrderRepository;
import com.dailymarket.order.repository.OrderStatusHistoryRepository;
import com.dailymarket.platform.events.DeliveryEvents.ShipmentUpdatedEvent;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.PaymentEvents.PaymentAuthorizedEvent;
import com.dailymarket.platform.events.PaymentEvents.PaymentFailedEvent;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Saga consumers: state moves forward once, stale or duplicate events change nothing. */
class OrderEventHandlerTest {

    private final OrderRepository orders = mock(OrderRepository.class);
    private final OrderStatusHistoryRepository history = mock(OrderStatusHistoryRepository.class);
    private final OrderItemRepository items = mock(OrderItemRepository.class);
    private final CheckoutSagaRepository sagas = mock(CheckoutSagaRepository.class);
    private final OutboxPublisher outbox = mock(OutboxPublisher.class);
    private final OrderLifecycle lifecycle = new OrderLifecycle(history, items, sagas, outbox,
            Clock.fixed(Instant.parse("2026-11-28T02:00:00Z"), ZoneOffset.UTC));
    private final OrderEventHandler handler = new OrderEventHandler(orders, mock(OrderFulfillmentRepository.class), lifecycle);

    private Order order(OrderStatus status, PaymentMethod method) {
        Order o = new Order();
        o.setId(7L);
        o.setOrderNumber("DM-12345678");
        o.setStatus(status);
        o.setPaymentMethod(method);
        o.setPaymentStatus(PaymentStatus.UNPAID);
        o.setTotalAmount(new BigDecimal("53.00"));
        when(orders.lockById(7L)).thenReturn(Optional.of(o));
        when(sagas.findByOrderId(anyLong())).thenReturn(Optional.empty());
        when(items.findByOrderIdOrderByLineNumber(anyLong())).thenReturn(List.of());
        return o;
    }

    @Test
    void paymentAuthorizedConfirmsOnce() {
        Order o = order(OrderStatus.ORDERED, PaymentMethod.FPX);
        PaymentAuthorizedEvent e = new PaymentAuthorizedEvent(7L, "DM-12345678", 1L, "fpx", new BigDecimal("53.00"), Instant.now());

        handler.paymentAuthorized(e);
        handler.paymentAuthorized(e);   // replay with a new event id: already confirmed → no second move

        assertThat(o.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(o.getPaymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(o.getPaidAt()).isNotNull();
        verify(outbox, times(1)).publish(eq("order"), eq(7L), eq(EventTypes.ORDER_STATUS_CHANGED), any());
    }

    @Test
    void codAuthorizationMeansCashDue() {
        Order o = order(OrderStatus.ORDERED, PaymentMethod.COD);
        handler.paymentAuthorized(new PaymentAuthorizedEvent(7L, "DM-12345678", 1L, "cod", new BigDecimal("53.00"), Instant.now()));
        assertThat(o.getPaymentStatus()).isEqualTo(PaymentStatus.COD_DUE);
        assertThat(o.getPaidAt()).isNull();
    }

    @Test
    void paymentFailureKeepsTheOrderAsUnpaid() {
        Order o = order(OrderStatus.ORDERED, PaymentMethod.CARD);
        handler.paymentFailed(new PaymentFailedEvent(7L, "DM-12345678", "card", "DECLINED", Instant.now()));

        assertThat(o.getStatus()).isEqualTo(OrderStatus.ORDERED);              // "Your order is saved as Unpaid."
        assertThat(o.getPaymentStatus()).isEqualTo(PaymentStatus.FAILED);
        verify(outbox, never()).publish(any(), any(), any(), any());
    }

    @Test
    void codStaysOrderedUntilStaffConfirm() {
        Order o = order(OrderStatus.ORDERED, PaymentMethod.COD);
        handler.paymentAuthorized(new PaymentAuthorizedEvent(7L, "DM-12345678", 1L, "cod", new BigDecimal("53.00"), Instant.now()));
        assertThat(o.getStatus()).isEqualTo(OrderStatus.ORDERED);
        verify(outbox, never()).publish(any(), any(), any(), any());
    }
    @Test
    void lateFailureForAConfirmedOrderIsIgnored() {
        Order o = order(OrderStatus.CONFIRMED, PaymentMethod.CARD);
        handler.paymentFailed(new PaymentFailedEvent(7L, "DM-12345678", "card", "DECLINED", Instant.now()));
        assertThat(o.getStatus()).isEqualTo(OrderStatus.CONFIRMED);
        verify(outbox, never()).publish(any(), any(), any(), any());
    }

    @Test
    void deliveredShipmentWalksForwardAndPublishesDelivered() {
        Order o = order(OrderStatus.PACKED, PaymentMethod.FPX);
        handler.shipmentUpdated(new ShipmentUpdatedEvent(7L, "DM-12345678", 3L, "delivered", "DMX1", "Ahmad", Instant.now()));

        assertThat(o.getStatus()).isEqualTo(OrderStatus.DELIVERED);
        verify(outbox, times(2)).publish(eq("order"), eq(7L), eq(EventTypes.ORDER_STATUS_CHANGED), any());
        verify(outbox).publish(eq("order"), eq(7L), eq(EventTypes.ORDER_DELIVERED), any());

        handler.shipmentUpdated(new ShipmentUpdatedEvent(7L, "DM-12345678", 3L, "out_for_delivery", "DMX1", "Ahmad", Instant.now()));
        assertThat(o.getStatus()).isEqualTo(OrderStatus.DELIVERED);   // stale: ignored
    }
}
