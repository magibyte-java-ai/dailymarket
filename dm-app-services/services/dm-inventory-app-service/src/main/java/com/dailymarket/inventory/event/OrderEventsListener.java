package com.dailymarket.inventory.event;

import com.dailymarket.inventory.service.ReservationService;
import com.dailymarket.platform.events.OrderEvents.OrderCanceledEvent;
import com.dailymarket.platform.events.OrderEvents.OrderCreatedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderStatusChangedEvent;
import com.dailymarket.platform.events.Topics;
import com.dailymarket.platform.kafka.EventReader;
import com.dailymarket.platform.persistence.inbox.InboxGuard;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** ORDER_PLACED → reserve (or reservation.failed); confirmed → commit; ORDER_CANCELED → release. */
@Component
public class OrderEventsListener {

    private final EventReader events;
    private final InboxGuard inbox;
    private final ReservationService reservations;

    public OrderEventsListener(EventReader events, InboxGuard inbox, ReservationService reservations) {
        this.events = events;
        this.inbox = inbox;
        this.reservations = reservations;
    }

    @KafkaListener(topics = Topics.ORDER_PLACED)
    @Transactional
    public void onOrderPlaced(ConsumerRecord<String, String> record) {
        if (!inbox.firstTime("inventory.order-placed", events.eventId(record))) return;
        reservations.reserve(events.read(record, OrderCreatedEvent.class));
    }

    @KafkaListener(topics = Topics.ORDER_CANCELED)
    @Transactional
    public void onOrderCanceled(ConsumerRecord<String, String> record) {
        if (!inbox.firstTime("inventory.order-canceled", events.eventId(record))) return;
        OrderCanceledEvent e = events.read(record, OrderCanceledEvent.class);
        reservations.release(e.orderId(), e.orderNumber());
    }

    @KafkaListener(topics = Topics.ORDER_STATUS_CHANGED)
    @Transactional
    public void onOrderStatusChanged(ConsumerRecord<String, String> record) {
        OrderStatusChangedEvent e = events.read(record, OrderStatusChangedEvent.class);
        if (!"confirmed".equals(e.toStatus())) return;
        if (!inbox.firstTime("inventory.order-confirmed", events.eventId(record))) return;
        reservations.commit(e.orderId(), e.orderNumber());
    }
}
