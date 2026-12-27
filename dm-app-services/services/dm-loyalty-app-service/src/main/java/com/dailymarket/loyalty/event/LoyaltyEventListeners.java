package com.dailymarket.loyalty.event;

import com.dailymarket.loyalty.service.LoyaltyEventService;
import com.dailymarket.platform.config.PlatformKafkaConfiguration.NonRetryableApiException;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.DatabaseErrors;
import com.dailymarket.platform.events.CareEvents.ClaimResolvedEvent;
import com.dailymarket.platform.events.CustomerEvents.CustomerDeletedEvent;
import com.dailymarket.platform.events.IdentityEvents.UserRegisteredEvent;
import com.dailymarket.platform.events.OrderEvents.OrderCanceledEvent;
import com.dailymarket.platform.events.OrderEvents.OrderCreatedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderDeliveredEvent;
import com.dailymarket.platform.events.PaymentEvents.RefundCompletedEvent;
import com.dailymarket.platform.events.Topics;
import com.dailymarket.platform.kafka.EventReader;
import com.dailymarket.platform.persistence.inbox.InboxGuard;
import java.util.function.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.dao.DataAccessException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kafka consumers (CONVENTIONS §5). Each one checks the inbox first, then delegates. Ledger trigger refusals
 * (INSUFFICIENT_BALANCE, POINTS_TOO_FEW, WALLET_FROZEN…) are translated by the platform's DatabaseErrors and, being
 * business errors that can never succeed on retry, sent straight to the DLT.
 */
@Component
public class LoyaltyEventListeners {

    private final InboxGuard inbox;
    private final EventReader events;
    private final LoyaltyEventService service;
    private final DatabaseErrors databaseErrors;

    public LoyaltyEventListeners(InboxGuard inbox, EventReader events, LoyaltyEventService service, DatabaseErrors databaseErrors) {
        this.inbox = inbox;
        this.events = events;
        this.service = service;
        this.databaseErrors = databaseErrors;
    }

    @KafkaListener(topics = Topics.USER_REGISTERED)
    @Transactional
    public void onUserRegistered(ConsumerRecord<String, String> record) {
        handle("loyalty.user-registered", record, UserRegisteredEvent.class, service::onUserRegistered);
    }

    @KafkaListener(topics = Topics.ORDER_PLACED)
    @Transactional
    public void onOrderPlaced(ConsumerRecord<String, String> record) {
        handle("loyalty.order-placed", record, OrderCreatedEvent.class, service::onOrderPlaced);
    }

    @KafkaListener(topics = Topics.ORDER_CANCELED)
    @Transactional
    public void onOrderCanceled(ConsumerRecord<String, String> record) {
        handle("loyalty.order-canceled", record, OrderCanceledEvent.class, service::onOrderCanceled);
    }

    @KafkaListener(topics = Topics.ORDER_DELIVERED)
    @Transactional
    public void onOrderDelivered(ConsumerRecord<String, String> record) {
        handle("loyalty.order-delivered", record, OrderDeliveredEvent.class, service::onOrderDelivered);
    }

    @KafkaListener(topics = Topics.REFUND_COMPLETED)
    @Transactional
    public void onRefundCompleted(ConsumerRecord<String, String> record) {
        handle("loyalty.refund-completed", record, RefundCompletedEvent.class, service::onRefundCompleted);
    }

    @KafkaListener(topics = Topics.CLAIM_RESOLVED)
    @Transactional
    public void onClaimResolved(ConsumerRecord<String, String> record) {
        handle("loyalty.claim-resolved", record, ClaimResolvedEvent.class, service::onClaimResolved);
    }

    @KafkaListener(topics = Topics.CUSTOMER_DELETED)
    @Transactional
    public void onCustomerDeleted(ConsumerRecord<String, String> record) {
        handle("loyalty.customer-deleted", record, CustomerDeletedEvent.class, service::onCustomerDeleted);
    }

    <T> void handle(String consumer, ConsumerRecord<String, String> record, Class<T> type, Consumer<T> action) {
        if (!inbox.firstTime(consumer, events.eventId(record))) return;
        T event = events.read(record, type);
        try {
            action.accept(event);
        } catch (ApiException ex) {
            throw NonRetryableApiException.wrapIfClientError(ex);
        } catch (DataAccessException ex) {
            throw databaseErrors.translate(ex).map(NonRetryableApiException::wrapIfClientError).orElse(ex);
        }
    }
}
