package com.dailymarket.platform.kafka;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;

/**
 * Reads events published through the outbox. Debezium's Outbox Event Router puts the event id in the {@code id}
 * header, the event type in {@code eventType}, and the JSON payload as the record value.
 *
 * <pre>
 * &#64;KafkaListener(topics = Topics.ORDER_PLACED)
 * &#64;Transactional
 * public void onOrderPlaced(ConsumerRecord&lt;String, String&gt; record) {
 *     if (!inbox.firstTime("inventory.order-placed", events.eventId(record))) return;   // already handled
 *     OrderCreatedEvent e = events.read(record, OrderCreatedEvent.class);
 *     ...
 * }
 * </pre>
 */
public class EventReader {

    public static final String ID_HEADER = "id";
    public static final String TYPE_HEADER = "eventType";

    private final ObjectMapper mapper;

    public EventReader(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    /** The outbox row id. Falls back to a stable id derived from topic/partition/offset if the header is missing. */
    public UUID eventId(ConsumerRecord<?, ?> record) {
        String id = header(record, ID_HEADER);
        if (id != null) {
            try {
                return UUID.fromString(id);
            } catch (IllegalArgumentException ignored) {
                // not a uuid: fall through
            }
        }
        String coordinates = record.topic() + "/" + record.partition() + "/" + record.offset();
        return UUID.nameUUIDFromBytes(coordinates.getBytes(StandardCharsets.UTF_8));
    }

    public String eventType(ConsumerRecord<?, ?> record) {
        return header(record, TYPE_HEADER);
    }

    public <T> T read(ConsumerRecord<?, String> record, Class<T> type) {
        try {
            String value = record.value();
            if (value != null && value.startsWith("\"")) {
                value = mapper.readValue(value, String.class);   // payload not expanded by the connector: unwrap
            }
            return mapper.readValue(value, type);
        } catch (Exception e) {
            throw new MalformedEventException("Can't read " + type.getSimpleName() + " from " + record.topic(), e);
        }
    }

    private static String header(ConsumerRecord<?, ?> record, String name) {
        Header h = record.headers().lastHeader(name);
        if (h == null || h.value() == null) return null;
        String v = new String(h.value(), StandardCharsets.UTF_8).trim();
        return v.length() > 1 && v.startsWith("\"") && v.endsWith("\"") ? v.substring(1, v.length() - 1) : v;
    }

    /** Not retryable: goes straight to the dead-letter topic. */
    public static class MalformedEventException extends RuntimeException {
        public MalformedEventException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
