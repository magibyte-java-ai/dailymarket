package com.dailymarket.platform.persistence.outbox;

import com.dailymarket.platform.security.CurrentUser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional outbox (reliable event publishing). Call it inside the service method that changes the data:
 * the event row commits or rolls back together with the business change, so an event is never lost and never
 * published for a change that didn't happen. Debezium reads {@code outbox_events} from the WAL and publishes to
 * {@code dm.<service>.<eventType>.v1}, keyed by {@code aggregateId}.
 *
 * <pre>
 * &#64;Transactional
 * public Order place(...) {
 *     Order order = orders.save(...);
 *     outbox.publish("order", order.getId(), EventTypes.ORDER_PLACED, new OrderCreatedEvent(...));
 *     return order;
 * }
 * </pre>
 */
public class OutboxPublisher {

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final String source;

    public OutboxPublisher(JdbcTemplate jdbc, ObjectMapper mapper, String source) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.source = source;
    }

    /** @return the event id (also the Kafka {@code id} header, and the consumers' inbox key). */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID publish(String aggregateType, Object aggregateId, String eventType, Object payload) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO outbox_events (id, aggregate_type, aggregate_id, event_type, payload, headers)
                VALUES (?, ?, ?, ?, ?::jsonb, ?::jsonb)
                """, id, aggregateType, String.valueOf(aggregateId), eventType, json(payload), json(headers()));
        return id;
    }

    private Map<String, Object> headers() {
        Map<String, Object> h = new LinkedHashMap<>();
        h.put("source", source);
        String traceId = MDC.get("traceId");
        if (traceId != null) h.put("trace_id", traceId);
        CurrentUser user = CurrentUser.current();
        if (user.isAuthenticated()) {
            h.put("actor", Map.of("type", user.isAdmin() ? "staff" : "customer", "id", String.valueOf(user.userId())));
        } else {
            h.put("actor", Map.of("type", "system"));
        }
        return h;
    }

    private String json(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Event payload is not serializable: " + value.getClass(), e);
        }
    }
}
