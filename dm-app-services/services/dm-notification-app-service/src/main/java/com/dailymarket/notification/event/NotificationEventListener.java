package com.dailymarket.notification.event;

import com.dailymarket.notification.service.EventNotificationService;
import com.dailymarket.notification.service.NotificationService;
import com.dailymarket.platform.events.CareEvents.ClaimResolvedEvent;
import com.dailymarket.platform.events.CustomerEvents.CustomerDeletedEvent;
import com.dailymarket.platform.events.DeliveryEvents.ShipmentUpdatedEvent;
import com.dailymarket.platform.events.IdentityEvents.UserRegisteredEvent;
import com.dailymarket.platform.events.LoyaltyEvents.ReferralRewardedEvent;
import com.dailymarket.platform.events.LoyaltyEvents.WalletChangedEvent;
import com.dailymarket.platform.events.NotificationRequestedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderCreatedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderStatusChangedEvent;
import com.dailymarket.platform.events.PaymentEvents.RefundCompletedEvent;
import com.dailymarket.platform.events.Topics;
import com.dailymarket.platform.kafka.EventReader;
import com.dailymarket.platform.persistence.inbox.InboxGuard;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Kafka consumers. Each handler checks the inbox first (at-least-once delivery → exactly-once effect). */
@Component
public class NotificationEventListener {

    private final InboxGuard inbox;
    private final EventReader events;
    private final EventNotificationService notify;
    private final NotificationService notifications;

    public NotificationEventListener(InboxGuard inbox, EventReader events, EventNotificationService notify,
                                     NotificationService notifications) {
        this.inbox = inbox;
        this.events = events;
        this.notify = notify;
        this.notifications = notifications;
    }

    @KafkaListener(topicPattern = Topics.NOTIFICATION_REQUESTED_PATTERN)
    @Transactional
    public void onNotificationRequested(ConsumerRecord<String, String> record) {
        UUID id = events.eventId(record);
        if (!inbox.firstTime("notification.notification-requested", id)) return;
        notify.requested(id, events.read(record, NotificationRequestedEvent.class));
    }

    @KafkaListener(topics = Topics.USER_REGISTERED)
    @Transactional
    public void onUserRegistered(ConsumerRecord<String, String> record) {
        UUID id = events.eventId(record);
        if (!inbox.firstTime("notification.user-registered", id)) return;
        notify.userRegistered(id, events.read(record, UserRegisteredEvent.class));
    }

    @KafkaListener(topics = Topics.ORDER_PLACED)
    @Transactional
    public void onOrderPlaced(ConsumerRecord<String, String> record) {
        UUID id = events.eventId(record);
        if (!inbox.firstTime("notification.order-placed", id)) return;
        notify.orderPlaced(id, events.read(record, OrderCreatedEvent.class));
    }

    @KafkaListener(topics = Topics.ORDER_STATUS_CHANGED)
    @Transactional
    public void onOrderStatusChanged(ConsumerRecord<String, String> record) {
        UUID id = events.eventId(record);
        if (!inbox.firstTime("notification.order-status-changed", id)) return;
        notify.orderStatusChanged(id, events.read(record, OrderStatusChangedEvent.class));
    }

    @KafkaListener(topics = Topics.SHIPMENT_UPDATED)
    @Transactional
    public void onShipmentUpdated(ConsumerRecord<String, String> record) {
        UUID id = events.eventId(record);
        if (!inbox.firstTime("notification.shipment-updated", id)) return;
        notify.shipmentUpdated(id, events.read(record, ShipmentUpdatedEvent.class));
    }

    @KafkaListener(topics = Topics.REFUND_COMPLETED)
    @Transactional
    public void onRefundCompleted(ConsumerRecord<String, String> record) {
        UUID id = events.eventId(record);
        if (!inbox.firstTime("notification.refund-completed", id)) return;
        notify.refundCompleted(id, events.read(record, RefundCompletedEvent.class));
    }

    @KafkaListener(topics = Topics.CLAIM_RESOLVED)
    @Transactional
    public void onClaimResolved(ConsumerRecord<String, String> record) {
        UUID id = events.eventId(record);
        if (!inbox.firstTime("notification.claim-resolved", id)) return;
        notify.claimResolved(id, events.read(record, ClaimResolvedEvent.class));
    }

    @KafkaListener(topics = Topics.WALLET_CHANGED)
    @Transactional
    public void onWalletChanged(ConsumerRecord<String, String> record) {
        UUID id = events.eventId(record);
        if (!inbox.firstTime("notification.wallet-changed", id)) return;
        notify.walletChanged(id, events.read(record, WalletChangedEvent.class));
    }

    @KafkaListener(topics = Topics.REFERRAL_REWARDED)
    @Transactional
    public void onReferralRewarded(ConsumerRecord<String, String> record) {
        UUID id = events.eventId(record);
        if (!inbox.firstTime("notification.referral-rewarded", id)) return;
        notify.referralRewarded(id, events.read(record, ReferralRewardedEvent.class));
    }

    @KafkaListener(topics = Topics.CUSTOMER_DELETED)
    @Transactional
    public void onCustomerDeleted(ConsumerRecord<String, String> record) {
        UUID id = events.eventId(record);
        if (!inbox.firstTime("notification.customer-deleted", id)) return;
        notifications.deleteCustomer(events.read(record, CustomerDeletedEvent.class).customerId());
    }
}
