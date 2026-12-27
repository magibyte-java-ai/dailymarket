package com.dailymarket.audit.event;

import com.dailymarket.audit.service.AuditService;
import com.dailymarket.platform.events.AdminActionEvent;
import com.dailymarket.platform.events.Topics;
import com.dailymarket.platform.kafka.EventReader;
import com.dailymarket.platform.persistence.inbox.InboxGuard;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Every service's admin.action topic (dm.<service>.admin.action.v1), subscribed by pattern. */
@Component
public class AdminActionListener {

    static final String CONSUMER = "audit.admin-action";

    private final InboxGuard inbox;
    private final EventReader events;
    private final AuditService audit;

    public AdminActionListener(InboxGuard inbox, EventReader events, AuditService audit) {
        this.inbox = inbox;
        this.events = events;
        this.audit = audit;
    }

    @KafkaListener(topicPattern = Topics.ADMIN_ACTION_PATTERN)
    @Transactional
    public void onAdminAction(ConsumerRecord<String, String> record) {
        UUID eventId = events.eventId(record);
        if (!inbox.firstTime(CONSUMER, eventId)) return;
        AdminActionEvent event = events.read(record, AdminActionEvent.class);
        audit.record(eventId, record.topic(), event);
    }
}
