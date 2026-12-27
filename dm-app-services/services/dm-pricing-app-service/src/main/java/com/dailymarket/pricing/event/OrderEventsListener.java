package com.dailymarket.pricing.event;

import com.dailymarket.platform.config.PlatformKafkaConfiguration.NonRetryableApiException;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.OrderEvents.OrderCanceledEvent;
import com.dailymarket.platform.events.OrderEvents.OrderCreatedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderStatusChangedEvent;
import com.dailymarket.platform.events.Topics;
import com.dailymarket.platform.kafka.EventReader;
import com.dailymarket.platform.persistence.inbox.InboxGuard;
import com.dailymarket.pricing.service.RedemptionService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** ORDER_PLACED → coupon redemption; ORDER_CANCELED → release it; confirmed → commit it. */
@Component
public class OrderEventsListener {

    private final EventReader events;
    private final InboxGuard inbox;
    private final RedemptionService redemptions;

    public OrderEventsListener(EventReader events, InboxGuard inbox, RedemptionService redemptions) {
        this.events = events;
        this.inbox = inbox;
        this.redemptions = redemptions;
    }

    @KafkaListener(topics = Topics.ORDER_PLACED)
    @Transactional
    public void onOrderPlaced(ConsumerRecord<String, String> record) {
        if (!inbox.firstTime("pricing.order-placed", events.eventId(record))) return;
        OrderCreatedEvent e = events.read(record, OrderCreatedEvent.class);
        try {
            redemptions.orderPlaced(e);
        } catch (ApiException ex) {
            throw NonRetryableApiException.wrapIfClientError(ex);
        }
    }

    @KafkaListener(topics = Topics.ORDER_CANCELED)
    @Transactional
    public void onOrderCanceled(ConsumerRecord<String, String> record) {
        if (!inbox.firstTime("pricing.order-canceled", events.eventId(record))) return;
        redemptions.orderCanceled(events.read(record, OrderCanceledEvent.class));
    }

    @KafkaListener(topics = Topics.ORDER_STATUS_CHANGED)
    @Transactional
    public void onOrderStatusChanged(ConsumerRecord<String, String> record) {
        OrderStatusChangedEvent e = events.read(record, OrderStatusChangedEvent.class);
        if (!"confirmed".equals(e.toStatus())) return;
        if (!inbox.firstTime("pricing.order-confirmed", events.eventId(record))) return;
        redemptions.orderConfirmed(e.orderId());
    }
}
