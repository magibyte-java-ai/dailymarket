package com.dailymarket.delivery.event;

import com.dailymarket.delivery.service.ShipmentService;
import com.dailymarket.platform.config.PlatformKafkaConfiguration.NonRetryableApiException;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.OrderEvents;
import com.dailymarket.platform.events.Topics;
import com.dailymarket.platform.kafka.EventReader;
import com.dailymarket.platform.persistence.inbox.InboxGuard;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Order events: book the slot and create the shipment, cancel, follow the order's status. */
@Component
public class DeliveryEventListener {

    private final InboxGuard inbox;
    private final EventReader events;
    private final ShipmentService shipments;

    public DeliveryEventListener(InboxGuard inbox, EventReader events, ShipmentService shipments) {
        this.inbox = inbox;
        this.events = events;
        this.shipments = shipments;
    }

    @KafkaListener(topics = Topics.ORDER_PLACED)
    @Transactional
    public void onOrderPlaced(ConsumerRecord<String, String> record) {
        if (!inbox.firstTime("delivery.order-placed", events.eventId(record))) return;
        try {
            shipments.onOrderPlaced(events.read(record, OrderEvents.OrderCreatedEvent.class));
        } catch (ApiException e) {
            throw NonRetryableApiException.wrapIfClientError(e);      // SLOT_FULL / SLOT_UNKNOWN → DLT
        }
    }

    @KafkaListener(topics = Topics.ORDER_CANCELED)
    @Transactional
    public void onOrderCanceled(ConsumerRecord<String, String> record) {
        if (!inbox.firstTime("delivery.order-canceled", events.eventId(record))) return;
        shipments.onOrderCanceled(events.read(record, OrderEvents.OrderCanceledEvent.class));
    }

    @KafkaListener(topics = Topics.ORDER_STATUS_CHANGED)
    @Transactional
    public void onOrderStatusChanged(ConsumerRecord<String, String> record) {
        if (!inbox.firstTime("delivery.order-status-changed", events.eventId(record))) return;
        shipments.onOrderStatusChanged(events.read(record, OrderEvents.OrderStatusChangedEvent.class));
    }
}