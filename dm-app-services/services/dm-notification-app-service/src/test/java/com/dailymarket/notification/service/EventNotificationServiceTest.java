package com.dailymarket.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.notification.client.OrderClient;
import com.dailymarket.notification.client.OrderClient.OrderRef;
import com.dailymarket.notification.domain.NotificationType;
import com.dailymarket.notification.service.NotificationDispatcher.DispatchRequest;
import com.dailymarket.platform.events.DeliveryEvents.ShipmentUpdatedEvent;
import com.dailymarket.platform.events.LoyaltyEvents.WalletChangedEvent;
import com.dailymarket.platform.events.NotificationRequestedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderStatusChangedEvent;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class EventNotificationServiceTest {

    NotificationDispatcher dispatcher = mock(NotificationDispatcher.class);
    OrderClient orders = mock(OrderClient.class);
    EventNotificationService service = new EventNotificationService(dispatcher, orders);

    private DispatchRequest captured() {
        ArgumentCaptor<DispatchRequest> c = ArgumentCaptor.forClass(DispatchRequest.class);
        verify(dispatcher).dispatch(c.capture());
        return c.getValue();
    }

    @Test
    void packedAnnouncesFinalTotalFromOrderService() {
        when(orders.byNumber("DM-888801")).thenReturn(new OrderRef(1L, "DM-888801", 1L, "packed", new BigDecimal("72.6")));
        service.orderStatusChanged(UUID.randomUUID(), new OrderStatusChangedEvent(1L, "DM-888801", 1L, "confirmed", "packed",
                "staff", 2L, null, Instant.now()));
        DispatchRequest r = captured();
        assertThat(r.templateCode()).isEqualTo("order.packed");
        assertThat(r.params()).containsEntry("finalTotal", "RM72.60");
        assertThat(r.link()).isEqualTo("/account/orders/DM-888801");
    }

    @Test
    void inTransitIsLeftToTheShipmentEvent() {
        service.orderStatusChanged(UUID.randomUUID(), new OrderStatusChangedEvent(1L, "DM-1", 1L, "packed", "in_transit",
                "staff", 2L, null, Instant.now()));
        verify(dispatcher, never()).dispatch(any());
    }

    @Test
    void outForDeliveryLooksUpTheCustomer() {
        when(orders.byNumber("DM-2")).thenReturn(new OrderRef(2L, "DM-2", 3L, "in_transit", null));
        service.shipmentUpdated(UUID.randomUUID(), new ShipmentUpdatedEvent(2L, "DM-2", 9L, "out_for_delivery", "DMX1", "Ahmad", Instant.now()));
        DispatchRequest r = captured();
        assertThat(r.customerId()).isEqualTo(3L);
        assertThat(r.params()).containsEntry("driver", "Ahmad");
    }

    @Test
    void walletDebitsAreNotAnnounced() {
        service.walletChanged(UUID.randomUUID(), new WalletChangedEvent(1L, new BigDecimal("-5.00"), BigDecimal.TEN, "checkout", Instant.now()));
        verify(dispatcher, never()).dispatch(any());
        service.walletChanged(UUID.randomUUID(), new WalletChangedEvent(1L, new BigDecimal("5"), BigDecimal.TEN, "Goodwill", Instant.now()));
        DispatchRequest r = captured();
        assertThat(r.type()).isEqualTo(NotificationType.WALLET);
        assertThat(r.params()).containsEntry("amount", "RM5.00");
    }

    @Test
    void requestedUsesDedupeKeyAsSource() {
        service.requested(UUID.randomUUID(), new NotificationRequestedEvent(4L, "stock.back", Map.of("product", "Wild Grouper"),
                List.of("push"), "stock.back:wild-grouper:4", Instant.now()));
        DispatchRequest r = captured();
        assertThat(r.type()).isEqualTo(NotificationType.STOCK);
        assertThat(r.sourceEventId()).isEqualTo(UUID.nameUUIDFromBytes("stock.back:wild-grouper:4".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void requestedWithoutCustomerIsSentDirectly() {
        service.requested(UUID.randomUUID(), new NotificationRequestedEvent(null, "auth.otp", Map.of("phone", "+60123456789", "code", "4821"),
                List.of("sms"), null, Instant.now()));
        verify(dispatcher, never()).dispatch(any());
        verify(dispatcher).sendDirect(any(), any(), any(), any(), any());
    }
}
