package com.dailymarket.review.event;

import com.dailymarket.platform.events.CustomerEvents.CustomerDeletedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderDeliveredEvent;
import com.dailymarket.platform.events.Topics;
import com.dailymarket.platform.kafka.EventReader;
import com.dailymarket.platform.persistence.inbox.InboxGuard;
import com.dailymarket.review.service.ReviewEventsService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ReviewEventListener {

    private final InboxGuard inbox;
    private final EventReader events;
    private final ReviewEventsService service;

    public ReviewEventListener(InboxGuard inbox, EventReader events, ReviewEventsService service) {
        this.inbox = inbox;
        this.events = events;
        this.service = service;
    }

    @KafkaListener(topics = Topics.ORDER_DELIVERED)
    @Transactional
    public void onOrderDelivered(ConsumerRecord<String, String> record) {
        if (!inbox.firstTime("review.order-delivered", events.eventId(record))) return;
        service.onOrderDelivered(events.read(record, OrderDeliveredEvent.class));
    }

    @KafkaListener(topics = Topics.CUSTOMER_DELETED)
    @Transactional
    public void onCustomerDeleted(ConsumerRecord<String, String> record) {
        if (!inbox.firstTime("review.customer-deleted", events.eventId(record))) return;
        service.onCustomerDeleted(events.read(record, CustomerDeletedEvent.class));
    }
}