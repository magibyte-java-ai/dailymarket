package com.dailymarket.customer.event;

import com.dailymarket.customer.service.RegistrationService;
import com.dailymarket.platform.events.IdentityEvents.UserRegisteredEvent;
import com.dailymarket.platform.events.Topics;
import com.dailymarket.platform.kafka.EventReader;
import com.dailymarket.platform.persistence.inbox.InboxGuard;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class UserRegisteredListener {

    static final String CONSUMER = "customer.user-registered";

    private final InboxGuard inbox;
    private final EventReader events;
    private final RegistrationService registration;

    public UserRegisteredListener(InboxGuard inbox, EventReader events, RegistrationService registration) {
        this.inbox = inbox;
        this.events = events;
        this.registration = registration;
    }

    @KafkaListener(topics = Topics.USER_REGISTERED)
    @Transactional
    public void onUserRegistered(ConsumerRecord<String, String> record) {
        if (!inbox.firstTime(CONSUMER, events.eventId(record))) return;
        registration.onUserRegistered(events.read(record, UserRegisteredEvent.class));
    }
}
