-- =====================================================================
-- V1__platform.sql  (applied FIRST to every service database)
-- Shared building blocks for all DailyMarket DM 2.0 databases:
-- extensions, updated_at trigger, monthly partition helpers, the
-- transactional outbox / inbox / idempotency tables, and the
-- least-privilege grant helper.
-- Requires PostgreSQL 17+ (identity columns on partitioned tables).
-- =====================================================================

-- ---------------------------------------------------------------------
-- Extensions (all ship with PostgreSQL's standard contrib package)
-- ---------------------------------------------------------------------
CREATE EXTENSION IF NOT EXISTS pgcrypto;     -- digest()/hmac() for token hashes; gen_random_uuid() is built in
CREATE EXTENSION IF NOT EXISTS citext;       -- case-insensitive e-mails, codes and labels
CREATE EXTENSION IF NOT EXISTS pg_trgm;      -- fast ILIKE '%…%' search (admin search, locations)
CREATE EXTENSION IF NOT EXISTS btree_gist;   -- equality columns inside EXCLUDE constraints

-- ---------------------------------------------------------------------
-- Conventions used by every schema
--   * Tables: plural snake_case. Columns: snake_case.
--   * Keys: id bigint GENERATED ALWAYS AS IDENTITY. Rows the API exposes
--     without a natural key also get public_id uuid (never expose
--     sequential ids in URLs). Natural keys stay UNIQUE (slug, code,
--     order_number…).
--   * Money: numeric(12,2) in MYR; percentages numeric(5,2).
--   * Time: timestamptz (UTC). Business dates: date (Asia/Kuala_Lumpur).
--   * Enumerations: text + CHECK, lower-case values exactly as the API.
--   * Audit: created_at / updated_at on every mutable table (updated_at
--     maintained by trigger); append-only tables have created_at only.
--   * Foreign keys always state ON DELETE and ON UPDATE.
--   * References to another service's data are plain bigint columns
--     (no cross-database FK), named <entity>_id and indexed.
-- ---------------------------------------------------------------------

-- updated_at maintenance
CREATE OR REPLACE FUNCTION set_updated_at() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
  NEW.updated_at := now();
  RETURN NEW;
END $$;

-- Attach set_updated_at to every table in the schema that has updated_at.
CREATE OR REPLACE FUNCTION attach_updated_at_triggers() RETURNS integer
LANGUAGE plpgsql AS $$
DECLARE r record; n integer := 0;
BEGIN
  FOR r IN
    SELECT c.relname
      FROM pg_class c
      JOIN pg_namespace s ON s.oid = c.relnamespace AND s.nspname = current_schema()
      JOIN pg_attribute a ON a.attrelid = c.oid AND a.attname = 'updated_at' AND NOT a.attisdropped
     WHERE c.relkind IN ('r','p') AND NOT c.relispartition
       AND NOT EXISTS (SELECT 1 FROM pg_trigger t WHERE t.tgrelid = c.oid AND t.tgname = 'trg_set_updated_at')
  LOOP
    EXECUTE format('CREATE TRIGGER trg_set_updated_at BEFORE UPDATE ON %I FOR EACH ROW EXECUTE FUNCTION set_updated_at()', r.relname);
    n := n + 1;
  END LOOP;
  RETURN n;
END $$;

-- ---------------------------------------------------------------------
-- Monthly range partitions for high-volume append-only logs.
-- create_monthly_partitions('audit_events', '2026-11-01', 13) creates
-- audit_events_2026_11 … plus audit_events_default (catches stray rows
-- so writes never fail; alert if it is ever non-empty).
-- Schedule ensure_partitions() monthly (pg_cron or a Spring job).
-- ---------------------------------------------------------------------
CREATE OR REPLACE FUNCTION create_monthly_partitions(p_parent text, p_from date, p_months integer)
RETURNS integer LANGUAGE plpgsql AS $$
DECLARE m integer; n integer := 0; s date; part text;
BEGIN
  FOR m IN 0 .. p_months - 1 LOOP
    s := (date_trunc('month', p_from) + make_interval(months => m))::date;
    part := format('%s_%s', p_parent, to_char(s, 'YYYY_MM'));
    IF to_regclass(part) IS NULL THEN
      EXECUTE format('CREATE TABLE %I PARTITION OF %I FOR VALUES FROM (%L) TO (%L)',
                     part, p_parent, s::text || ' 00:00:00+00', (s + interval '1 month')::date::text || ' 00:00:00+00');
      n := n + 1;
    END IF;
  END LOOP;
  IF to_regclass(p_parent || '_default') IS NULL THEN
    EXECUTE format('CREATE TABLE %I PARTITION OF %I DEFAULT', p_parent || '_default', p_parent);
  END IF;
  RETURN n;
END $$;

CREATE OR REPLACE FUNCTION ensure_partitions() RETURNS integer
LANGUAGE plpgsql AS $$
DECLARE r record; n integer := 0;
BEGIN
  FOR r IN
    SELECT c.relname FROM pg_class c
      JOIN pg_namespace s ON s.oid = c.relnamespace AND s.nspname = current_schema()
     WHERE c.relkind = 'p' AND NOT c.relispartition
  LOOP
    n := n + create_monthly_partitions(r.relname, (date_trunc('month', now()) - interval '1 month')::date, 14);
  END LOOP;
  RETURN n;
END $$;

-- ---------------------------------------------------------------------
-- Reliable messaging
-- ---------------------------------------------------------------------
-- Transactional outbox: written in the SAME transaction as the business
-- change; Debezium (Outbox Event Router) publishes rows to Kafka.
CREATE TABLE outbox_events (
    id              uuid         PRIMARY KEY DEFAULT gen_random_uuid(),   -- event_id
    aggregate_type  text         NOT NULL,                                -- 'order', 'product' → topic
    aggregate_id    text         NOT NULL,                                -- Kafka message key
    event_type      text         NOT NULL,                                -- 'order.placed'
    schema_version  smallint     NOT NULL DEFAULT 1 CHECK (schema_version > 0),
    payload         jsonb        NOT NULL,
    headers         jsonb        NOT NULL DEFAULT '{}'::jsonb,            -- trace_id, actor
    created_at      timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_outbox_events_created_at ON outbox_events USING brin (created_at);
COMMENT ON TABLE outbox_events IS 'APPEND-ONLY: transactional outbox read by Debezium; purged after 3 days';

-- Inbox: consumer de-duplication. INSERT … ON CONFLICT DO NOTHING in the
-- handler's transaction; 0 rows inserted = already processed.
CREATE TABLE inbox_events (
    consumer        text         NOT NULL,
    event_id        uuid         NOT NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (consumer, event_id)
);
CREATE INDEX idx_inbox_events_created_at ON inbox_events USING brin (created_at);

-- Idempotency-Key header for unsafe API calls (orders, refunds, wallet).
CREATE TABLE idempotency_keys (
    principal_id    text         NOT NULL,                                -- customer / staff / guest cart id
    idempotency_key text         NOT NULL,
    request_hash    bytea        NOT NULL,                                -- sha256(method + path + body)
    status          text         NOT NULL CHECK (status IN ('in_progress','completed')),
    response_code   smallint,
    response_body   jsonb,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    updated_at      timestamptz  NOT NULL DEFAULT now(),
    expires_at      timestamptz  NOT NULL DEFAULT now() + interval '24 hours',
    PRIMARY KEY (principal_id, idempotency_key)
);
CREATE INDEX idx_idempotency_keys_expires_at ON idempotency_keys (expires_at);

-- ---------------------------------------------------------------------
-- Least privilege for the runtime role. Migrations run as the schema
-- owner; the Spring Boot service connects as <service>_app with DML
-- only. Tables whose comment starts with 'APPEND-ONLY' (ledgers,
-- histories, audit) get INSERT + SELECT only.
-- ---------------------------------------------------------------------
CREATE OR REPLACE FUNCTION apply_app_grants(p_role text) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE r record;
BEGIN
  EXECUTE format('GRANT USAGE ON SCHEMA %I TO %I', current_schema(), p_role);
  EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA %I TO %I', current_schema(), p_role);
  EXECUTE format('GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA %I TO %I', current_schema(), p_role);
  FOR r IN
    SELECT c.relname FROM pg_class c
      JOIN pg_namespace s ON s.oid = c.relnamespace AND s.nspname = current_schema()
     WHERE c.relkind IN ('r','p')
       AND obj_description(COALESCE(pg_partition_root(c.oid), c.oid), 'pg_class') LIKE 'APPEND-ONLY%'
  LOOP
    EXECUTE format('REVOKE UPDATE, DELETE, TRUNCATE ON %I FROM %I', r.relname, p_role);
  END LOOP;
END $$;
