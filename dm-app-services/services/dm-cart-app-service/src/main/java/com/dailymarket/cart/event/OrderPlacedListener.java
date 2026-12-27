package com.dailymarket.cart.event;

import com.dailymarket.cart.service.CartService;
import com.dailymarket.platform.events.OrderEvents.OrderCreatedEvent;
import com.dailymarket.platform.events.Topics;
import com.dailymarket.platform.kafka.EventReader;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * ORDER_PLACED → remove the ordered lines and the coupon from the order's cart. Redis has no inbox table, so
 * idempotency is a SET NX on {@code cart:processed:{eventId}} (with TTL) inside {@link CartService#orderPlaced}.
 */
@Component
public class OrderPlacedListener {

    private final EventReader events;
    private final CartService carts;

    public OrderPlacedListener(EventReader events, CartService carts) {
        this.events = events;
        this.carts = carts;
    }

    @KafkaListener(topics = Topics.ORDER_PLACED)
    public void onOrderPlaced(ConsumerRecord<String, String> record) {
        carts.orderPlaced(events.eventId(record).toString(), events.read(record, OrderCreatedEvent.class));
    }
}
