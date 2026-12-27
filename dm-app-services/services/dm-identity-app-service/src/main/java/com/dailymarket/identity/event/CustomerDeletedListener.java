package com.dailymarket.identity.event;

import com.dailymarket.identity.service.UserAccountService;
import com.dailymarket.platform.events.CustomerEvents.CustomerDeletedEvent;
import com.dailymarket.platform.events.Topics;
import com.dailymarket.platform.kafka.EventReader;
import com.dailymarket.platform.persistence.inbox.InboxGuard;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** customer.deleted (PDPA erasure): anonymise the login and revoke its tokens. */
@Component
public class CustomerDeletedListener {

    private final InboxGuard inbox;
    private final EventReader events;
    private final UserAccountService accounts;

    public CustomerDeletedListener(InboxGuard inbox, EventReader events, UserAccountService accounts) {
        this.inbox = inbox;
        this.events = events;
        this.accounts = accounts;
    }

    @KafkaListener(topics = Topics.CUSTOMER_DELETED)
    @Transactional
    public void onCustomerDeleted(ConsumerRecord<String, String> record) {
        if (!inbox.firstTime("identity.customer-deleted", events.eventId(record))) return;
        accounts.anonymise(events.read(record, CustomerDeletedEvent.class).customerId());
    }
}
