package com.dailymarket.payment.event;

import com.dailymarket.payment.service.SettlementService;
import com.dailymarket.platform.config.PlatformKafkaConfiguration.NonRetryableApiException;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.CareEvents.ClaimResolvedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderAdjustedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderCanceledEvent;
import com.dailymarket.platform.events.OrderEvents.OrderDeliveredEvent;
import com.dailymarket.platform.events.Topics;
import com.dailymarket.platform.kafka.EventReader;
import com.dailymarket.platform.persistence.inbox.InboxGuard;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** ORDER_CANCELED, ORDER_ADJUSTED, ORDER_DELIVERED and CLAIM_RESOLVED. Each runs once per event (inbox) in one DB transaction. */
@Component
public class PaymentEventListeners {

    private final InboxGuard inbox;
    private final EventReader events;
    private final SettlementService settlement;

    public PaymentEventListeners(InboxGuard inbox, EventReader events, SettlementService settlement) {
        this.inbox = inbox;
        this.events = events;
        this.settlement = settlement;
    }

    @KafkaListener(topics = Topics.ORDER_CANCELED)
    @Transactional
    public void onOrderCanceled(ConsumerRecord<String, String> record) {
        if (!inbox.firstTime("payment.order-canceled", events.eventId(record))) return;
        OrderCanceledEvent e = events.read(record, OrderCanceledEvent.class);
        run(() -> settlement.onOrderCanceled(e));
    }

    @KafkaListener(topics = Topics.ORDER_ADJUSTED)
    @Transactional
    public void onOrderAdjusted(ConsumerRecord<String, String> record) {
        UUID id = events.eventId(record);
        if (!inbox.firstTime("payment.order-adjusted", id)) return;
        OrderAdjustedEvent e = events.read(record, OrderAdjustedEvent.class);
        run(() -> settlement.onOrderAdjusted(e, id.toString()));
    }

    @KafkaListener(topics = Topics.ORDER_DELIVERED)
    @Transactional
    public void onOrderDelivered(ConsumerRecord<String, String> record) {
        if (!inbox.firstTime("payment.order-delivered", events.eventId(record))) return;
        OrderDeliveredEvent e = events.read(record, OrderDeliveredEvent.class);
        run(() -> settlement.onOrderDelivered(e));
    }

    @KafkaListener(topics = Topics.CLAIM_RESOLVED)
    @Transactional
    public void onClaimResolved(ConsumerRecord<String, String> record) {
        if (!inbox.firstTime("payment.claim-resolved", events.eventId(record))) return;
        ClaimResolvedEvent e = events.read(record, ClaimResolvedEvent.class);
        run(() -> settlement.onClaimResolved(e));
    }

    private static void run(Runnable handler) {
        try {
            handler.run();
        } catch (ApiException ex) {
            throw NonRetryableApiException.wrapIfClientError(ex);   // business refusals go straight to the DLT
        }
    }
}
