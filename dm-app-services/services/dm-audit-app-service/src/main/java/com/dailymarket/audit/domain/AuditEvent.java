package com.dailymarket.audit.domain;

import com.dailymarket.platform.persistence.jpa.CreatedAtEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Map;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * One staff action (audit_events, append-only, partitioned by month on created_at; PK is (id, created_at)).
 * Rows are written with a plain INSERT … ON CONFLICT DO NOTHING by {@code AuditEventWriter}; JPA only reads them.
 *
 * <p>{@code action} holds the machine action code ("product.update"); {@code detail} holds the human summary.
 */
@Entity
@Immutable
@Table(name = "audit_events")
@Getter
public class AuditEvent extends CreatedAtEntity {

    @Id
    private Long id;

    @Column(name = "event_id", nullable = false)
    private UUID eventId;

    @Column(name = "service_name", nullable = false)
    private String serviceName;

    @Column(name = "actor_type", nullable = false)
    private String actorType;

    @Column(name = "staff_member_id")
    private Long staffMemberId;

    @Column(name = "staff_name")
    private String staffName;

    @Column(name = "role_code")
    private String roleCode;

    @Column(name = "action", nullable = false)
    private String action;

    @Column(name = "detail")
    private String detail;

    @Column(name = "entity_type", nullable = false)
    private String entityType;

    @Column(name = "entity_id", nullable = false)
    private String entityId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "before_state", columnDefinition = "jsonb")
    private Map<String, Object> beforeState;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "after_state", columnDefinition = "jsonb")
    private Map<String, Object> afterState;

    @Column(name = "trace_id")
    private String traceId;

    protected AuditEvent() {}
}
