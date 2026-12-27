-- =====================================================================
-- dm_notification · notification-service
-- APIs: GET /me/notifications, POST /me/notifications/read,
--       POST /internal/notifications (send on chosen channels)
-- Preferences are owned by dm_customer and copied here from events, so
-- sending never has to call another service.
-- =====================================================================

CREATE TABLE notification_templates (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                citext       NOT NULL UNIQUE,                -- "order.out_for_delivery"
    description         text,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now()
);

-- Template text per channel and language (Mustache placeholders).
CREATE TABLE notification_template_contents (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    template_id         bigint       NOT NULL REFERENCES notification_templates (id) ON DELETE CASCADE ON UPDATE CASCADE,
    channel             text         NOT NULL CHECK (channel IN ('in_app','push','email','sms','whatsapp')),
    language_code       text         NOT NULL CHECK (language_code IN ('en','zh','ms')),
    subject             text,
    body                text         NOT NULL,                       -- "Order {{orderId}} is on the way with {{driver}}."
    provider_template   text,                                        -- pre-approved WhatsApp template name
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_notification_template_contents UNIQUE (template_id, channel, language_code)
);

-- Bell items. Notification { id, type order|promo|stock, title, body, link, orderId, at, read }
CREATE TABLE notifications (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id           uuid         NOT NULL DEFAULT gen_random_uuid() UNIQUE,  -- API "nt_…"
    customer_id         bigint       NOT NULL,                       -- → dm_customer.customer_profiles.id
    notification_type   text         NOT NULL CHECK (notification_type IN ('order','promo','stock','wallet','review')),
    template_id         bigint       REFERENCES notification_templates (id) ON DELETE SET NULL ON UPDATE CASCADE,
    title               text         NOT NULL,                       -- rendered in the customer's language
    body                text         NOT NULL,
    link_url            text,                                        -- "#/account/orders/DM-888805"
    order_number        citext,
    source_event_id     uuid,                                        -- one notification per Kafka event
    read_at             timestamptz,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_notifications_source_event UNIQUE (customer_id, source_event_id)
);
CREATE INDEX idx_notifications_feed ON notifications (customer_id, created_at DESC);
CREATE INDEX idx_notifications_unread ON notifications (customer_id) WHERE read_at IS NULL;
CREATE INDEX idx_notifications_template_id ON notifications (template_id) WHERE template_id IS NOT NULL;

-- One row per channel attempt; API returns these ids ("msg_…"). Partitioned by month.
CREATE TABLE notification_deliveries (
    id                  bigint       GENERATED ALWAYS AS IDENTITY,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    notification_id     bigint       NOT NULL REFERENCES notifications (id) ON DELETE CASCADE ON UPDATE CASCADE,
    channel             text         NOT NULL CHECK (channel IN ('push','email','sms','whatsapp')),
    provider            text         NOT NULL,                       -- FCM, SES, WhatsApp Cloud API…
    provider_message_id text,
    status              text         NOT NULL DEFAULT 'queued' CHECK (status IN ('queued','sent','delivered','failed','suppressed')),
    attempts            smallint     NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    last_error          text,
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (id, created_at)
) PARTITION BY RANGE (created_at);
CREATE INDEX idx_notification_deliveries_notification_id ON notification_deliveries (notification_id);
CREATE INDEX idx_notification_deliveries_retry ON notification_deliveries (created_at) WHERE status IN ('queued','failed');

-- Copy of dm_customer notification_preferences (from customer.notification_prefs.changed).
CREATE TABLE customer_channel_preferences (
    customer_id         bigint       NOT NULL,                       -- → dm_customer.customer_profiles.id
    topic               text         NOT NULL CHECK (topic IN ('order','promo','stock')),
    channel             text         NOT NULL CHECK (channel IN ('email','sms','whatsapp','push')),
    is_enabled          boolean      NOT NULL,
    source_version      bigint       NOT NULL DEFAULT 0,             -- ignore older events
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (customer_id, topic, channel)
);

CREATE TABLE device_tokens (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id         bigint       NOT NULL,                       -- → dm_customer.customer_profiles.id
    platform            text         NOT NULL CHECK (platform IN ('ios','android','web')),
    token_hash          bytea        NOT NULL UNIQUE,
    token_encrypted     bytea        NOT NULL,
    last_seen_at        timestamptz  NOT NULL DEFAULT now(),
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_device_tokens_customer_id ON device_tokens (customer_id);

-- View: bell badge count (meta.unread).
CREATE VIEW unread_notification_counts AS
SELECT customer_id, count(*) AS unread_count, max(created_at) AS latest_at
  FROM notifications
 WHERE read_at IS NULL
 GROUP BY customer_id;

SELECT attach_updated_at_triggers();
SELECT ensure_partitions();
