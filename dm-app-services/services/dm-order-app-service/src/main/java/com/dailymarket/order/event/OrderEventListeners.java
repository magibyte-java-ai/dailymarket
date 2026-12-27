package com.dailymarket.order.event;

import com.dailymarket.order.service.OrderEventHandler;
import com.dailymarket.platform.config.PlatformKafkaConfiguration.NonRetryableApiException;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.DeliveryEvents.ShipmentUpdatedEvent;
import com.dailymarket.platform.events.InventoryEvents.StockReservationFailedEvent;
import com.dailymarket.platform.events.PaymentEvents.PaymentAuthorizedEvent;
import com.dailymarket.platform.events.PaymentEvents.PaymentFailedEvent;
import com.dailymarket.platform.events.PaymentEvents.RefundCompletedEvent;
import com.dailymarket.platform.events.Topics;
import com.dailymarket.platform.kafka.EventReader;
import com.dailymarket.platform.persistence.inbox.InboxGuard;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Saga consumers. Inbox first (exactly-once effect), then the handler, all in one transaction. */
@Component
@RequiredArgsConstructor
public class OrderEventListeners {

    private final InboxGuard inbox;
    private final EventReader events;
    private final OrderEventHandler handler;

    @KafkaListener(topics = Topics.PAYMENT_AUTHORIZED)
    @Transactional
    public void onPaymentAuthorized(ConsumerRecord<String, String> record) {
        handle("order.payment-authorized", record, PaymentAuthorizedEvent.class, handler::paymentAuthorized);
    }

    @KafkaListener(topics = Topics.PAYMENT_FAILED)
    @Transactional
    public void onPaymentFailed(ConsumerRecord<String, String> record) {
        handle("order.payment-failed", record, PaymentFailedEvent.class, handler::paymentFailed);
    }

    @KafkaListener(topics = Topics.STOCK_RESERVATION_FAILED)
    @Transactional
    public void onStockReservationFailed(ConsumerRecord<String, String> record) {
        handle("order.reservation-failed", record, StockReservationFailedEvent.class, handler::stockReservationFailed);
    }

    @KafkaListener(topics = Topics.SHIPMENT_UPDATED)
    @Transactional
    public void onShipmentUpdated(ConsumerRecord<String, String> record) {
        handle("order.shipment-updated", record, ShipmentUpdatedEvent.class, handler::shipmentUpdated);
    }

    @KafkaListener(topics = Topics.REFUND_COMPLETED)
    @Transactional
    public void onRefundCompleted(ConsumerRecord<String, String> record) {
        handle("order.refund-completed", record, RefundCompletedEvent.class, handler::refundCompleted);
    }

    private <T> void handle(String consumer, ConsumerRecord<String, String> record, Class<T> type, Consumer<T> action) {
        if (!inbox.firstTime(consumer, events.eventId(record))) return;
        T event = events.read(record, type);
        try {
            action.accept(event);
        } catch (ApiException ex) {
            throw NonRetryableApiException.wrapIfClientError(ex);
        }
    }
}
