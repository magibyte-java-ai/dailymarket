package com.dailymarket.audit.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Append-only insert into the partitioned audit_events table. A replayed event (same event_id + created_at) is ignored. */
@Repository
public class AuditEventWriter {

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public AuditEventWriter(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public record NewAuditEvent(
            UUID eventId, OffsetDateTime createdAt, String serviceName, String actorType, Long staffMemberId,
            String staffName, String roleCode, String action, String detail, String entityType, String entityId,
            Map<String, Object> beforeState, Map<String, Object> afterState, String traceId) {}

    /** @return true when a row was inserted, false for a duplicate. */
    public boolean insert(NewAuditEvent e) {
        return jdbc.update("""
                INSERT INTO audit_events (created_at, event_id, service_name, actor_type, staff_member_id, staff_name,
                                          role_code, action, detail, entity_type, entity_id, before_state, after_state, trace_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb, ?)
                ON CONFLICT DO NOTHING
                """,
                Timestamp.from(e.createdAt().toInstant()), e.eventId(), e.serviceName(), e.actorType(), e.staffMemberId(),
                e.staffName(), e.roleCode(), e.action(), e.detail(), e.entityType(), e.entityId(),
                json(e.beforeState()), json(e.afterState()), e.traceId()) == 1;
    }

    private String json(Map<String, Object> value) {
        if (value == null) return null;
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Audit details are not serialisable", ex);
        }
    }
}
