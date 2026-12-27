-- =====================================================================
-- dm_audit · audit-service
-- API: GET /admin/audit-log?staff=&page= → { id, at, staff, action, detail }
-- Fed from Kafka (dm.*.admin.action.v1), so a service can't skip it.
-- Append-only and partitioned by month; old partitions go to S3 (7 years).
-- =====================================================================

CREATE TABLE audit_events (
    id                  bigint       GENERATED ALWAYS AS IDENTITY,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    event_id            uuid         NOT NULL,                       -- Kafka envelope id
    service_name        text         NOT NULL CHECK (service_name IN ('identity','customer','catalog','content','pricing','inventory',
                                                                      'order','payment','loyalty','delivery','review','care','notification')),
    actor_type          text         NOT NULL CHECK (actor_type IN ('staff','system','customer')),
    staff_member_id     bigint,                                      -- → dm_identity.staff_members.id
    staff_name          text,                                        -- "Aina Rahman"
    role_code           text,
    action              text         NOT NULL,                       -- "Refund RM5.00 on DM-888805"
    detail              text,                                        -- "wallet · Goodwill"
    entity_type         text         NOT NULL,                       -- 'order', 'product', 'role'
    entity_id           text         NOT NULL,
    before_state        jsonb,
    after_state         jsonb,
    trace_id            text,
    PRIMARY KEY (id, created_at),
    CONSTRAINT uq_audit_events_event_id UNIQUE (event_id, created_at),   -- replayed events are ignored
    CONSTRAINT chk_audit_events_staff CHECK (actor_type <> 'staff' OR staff_member_id IS NOT NULL)
) PARTITION BY RANGE (created_at);
CREATE INDEX idx_audit_events_recent ON audit_events (created_at DESC);
CREATE INDEX idx_audit_events_staff ON audit_events (staff_member_id, created_at DESC) WHERE staff_member_id IS NOT NULL;
CREATE INDEX idx_audit_events_entity ON audit_events (entity_type, entity_id, created_at DESC);
COMMENT ON TABLE audit_events IS 'APPEND-ONLY: staff action log';

SELECT ensure_partitions();
