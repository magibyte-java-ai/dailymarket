package com.dailymarket.platform.persistence.inbox;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Idempotent consumers. Kafka delivers at least once; call {@link #firstTime} at the start of the listener's
 * transaction. It inserts (consumer, event_id) into {@code inbox_events}; if the row already exists the event was
 * handled before and the listener returns without doing anything. Because the insert is in the same transaction as
 * the listener's changes, a crash before commit leaves neither, and the redelivered event is processed once.
 */
public class InboxGuard {

    private final JdbcTemplate jdbc;

    public InboxGuard(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * @param consumer a stable name for this handler, e.g. "inventory.order-placed"
     * @return true the first time this handler sees the event; false for duplicates
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean firstTime(String consumer, UUID eventId) {
        return jdbc.update("INSERT INTO inbox_events (consumer, event_id) VALUES (?, ?) ON CONFLICT DO NOTHING",
                consumer, eventId) == 1;
    }
}
