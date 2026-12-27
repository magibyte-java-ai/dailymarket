-- =====================================================================
-- dm_customer · customer-service
-- APIs: GET/PATCH/DELETE /me, /me/addresses, PUT /me/location, /wishlist,
--       PUT /me/consents, /me/cookie-consent, /me/notification-preferences,
--       /me/einvoice-profile, GET/DELETE /me/cards, GET /me/export,
--       /admin/customers (get, block, notes)
-- customer_profiles.id is the dm_identity users.id of the same person.
-- =====================================================================

CREATE TABLE customer_profiles (
    id                      bigint       PRIMARY KEY,                    -- → dm_identity.users.id (same person, 1:1; created on user.registered)
    full_name               text         CHECK (length(full_name) <= 120),
    display_name            text         CHECK (length(display_name) <= 60),   -- "Priya S." on reviews
    preferred_language      text         NOT NULL DEFAULT 'en' CHECK (preferred_language IN ('en','zh','ms')),
    location_name           text,                                        -- PUT /me/location "Mont Kiara"
    location_area           text,
    location_postcode       char(5)      CHECK (location_postcode ~ '^[0-9]{5}$'),
    substitution_preference text         NOT NULL DEFAULT 'similar' CHECK (substitution_preference IN ('similar','call','refund')),
    is_blocked              boolean      NOT NULL DEFAULT false,         -- CUSTOMER_BLOCKED (403) at checkout
    blocked_reason          text,
    deletion_reason         text,
    deleted_at              timestamptz,                                 -- PII anonymised; row kept for history
    created_at              timestamptz  NOT NULL DEFAULT now(),
    updated_at              timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT chk_customer_profiles_block_reason CHECK (NOT is_blocked OR blocked_reason IS NOT NULL)
);
CREATE INDEX idx_customer_profiles_blocked ON customer_profiles (id) WHERE is_blocked;

CREATE TABLE customer_addresses (
    id                      bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id               uuid         NOT NULL DEFAULT gen_random_uuid() UNIQUE,
    customer_id             bigint       NOT NULL REFERENCES customer_profiles (id) ON DELETE CASCADE ON UPDATE CASCADE,
    label                   citext       NOT NULL CHECK (length(label) BETWEEN 1 AND 40),
    recipient_name          text         NOT NULL,
    phone                   text         NOT NULL CHECK (phone ~ '^\+?[0-9 -]{9,15}$'),
    address_line1           text         NOT NULL,
    address_line2           text,
    city                    text         NOT NULL,
    state                   text         NOT NULL,
    postcode                char(5)      NOT NULL CHECK (postcode ~ '^[0-9]{5}$'),
    latitude                numeric(9,6) CHECK (latitude BETWEEN -90 AND 90),
    longitude               numeric(9,6) CHECK (longitude BETWEEN -180 AND 180),
    is_default              boolean      NOT NULL DEFAULT false,
    created_at              timestamptz  NOT NULL DEFAULT now(),
    updated_at              timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_customer_addresses_label UNIQUE (customer_id, label)  -- LABEL_TAKEN (409)
);
CREATE UNIQUE INDEX uq_customer_addresses_one_default ON customer_addresses (customer_id) WHERE is_default;

CREATE TABLE wishlist_items (
    customer_id             bigint       NOT NULL REFERENCES customer_profiles (id) ON DELETE CASCADE ON UPDATE CASCADE,
    product_id              bigint       NOT NULL,                       -- → dm_catalog.products.id
    created_at              timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (customer_id, product_id)
);
CREATE INDEX idx_wishlist_items_recent ON wishlist_items (customer_id, created_at DESC);

-- PDPA consent history (PUT /me/consents, checkout). Newest row per purpose wins.
CREATE TABLE consents (
    id                      bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id             bigint       NOT NULL REFERENCES customer_profiles (id) ON DELETE CASCADE ON UPDATE CASCADE,
    purpose                 text         NOT NULL CHECK (purpose IN ('pdpa','marketing')),
    is_granted              boolean      NOT NULL,
    policy_version          text         NOT NULL,
    source                  text         NOT NULL CHECK (source IN ('signup','checkout','account')),
    created_at              timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_consents_latest ON consents (customer_id, purpose, created_at DESC);
COMMENT ON TABLE consents IS 'APPEND-ONLY: PDPA consent history';

-- PUT /me/cookie-consent: logged-in customers or anonymous devices.
CREATE TABLE cookie_consents (
    id                      bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id             bigint       UNIQUE REFERENCES customer_profiles (id) ON DELETE CASCADE ON UPDATE CASCADE,
    device_id               uuid         UNIQUE,
    allows_analytics        boolean      NOT NULL,
    allows_marketing        boolean      NOT NULL,
    policy_version          text         NOT NULL,
    created_at              timestamptz  NOT NULL DEFAULT now(),
    updated_at              timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT chk_cookie_consents_subject CHECK (num_nonnulls(customer_id, device_id) = 1)
);

-- PUT /me/notification-preferences { order|promo|stock: { email, sms, whatsapp, push } }
CREATE TABLE notification_preferences (
    customer_id             bigint       NOT NULL REFERENCES customer_profiles (id) ON DELETE CASCADE ON UPDATE CASCADE,
    topic                   text         NOT NULL CHECK (topic IN ('order','promo','stock')),
    channel                 text         NOT NULL CHECK (channel IN ('email','sms','whatsapp','push')),
    is_enabled              boolean      NOT NULL,
    created_at              timestamptz  NOT NULL DEFAULT now(),
    updated_at              timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (customer_id, topic, channel)
);

-- PUT /me/einvoice-profile (LHDN MyInvois buyer). Tax and ID numbers are encrypted by the app.
CREATE TABLE einvoice_profiles (
    customer_id             bigint       PRIMARY KEY REFERENCES customer_profiles (id) ON DELETE CASCADE ON UPDATE CASCADE,
    buyer_name              text         NOT NULL,
    tin_encrypted           bytea        NOT NULL,
    id_number_encrypted     bytea        NOT NULL,                       -- NRIC / passport / BRN
    email                   citext       NOT NULL CHECK (email ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$'),
    billing_address         text         NOT NULL,
    created_at              timestamptz  NOT NULL DEFAULT now(),
    updated_at              timestamptz  NOT NULL DEFAULT now()
);

-- GET/DELETE /me/cards: iPay88 tokens only; card numbers never reach us.
CREATE TABLE payment_cards (
    id                      bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id               uuid         NOT NULL DEFAULT gen_random_uuid() UNIQUE,
    customer_id             bigint       NOT NULL REFERENCES customer_profiles (id) ON DELETE CASCADE ON UPDATE CASCADE,
    gateway_token_encrypted bytea        NOT NULL,
    brand                   text         NOT NULL CHECK (brand IN ('visa','mastercard','amex','unionpay')),
    last4                   char(4)      NOT NULL CHECK (last4 ~ '^[0-9]{4}$'),
    expiry_month            smallint     NOT NULL CHECK (expiry_month BETWEEN 1 AND 12),
    expiry_year             smallint     NOT NULL CHECK (expiry_year BETWEEN 2024 AND 2100),
    is_default              boolean      NOT NULL DEFAULT false,
    created_at              timestamptz  NOT NULL DEFAULT now(),
    updated_at              timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_payment_cards_customer_id ON payment_cards (customer_id);
CREATE UNIQUE INDEX uq_payment_cards_one_default ON payment_cards (customer_id) WHERE is_default;

-- GET /me/export (PDPA access request), produced asynchronously.
CREATE TABLE data_export_requests (
    id                      bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id             bigint       NOT NULL REFERENCES customer_profiles (id) ON DELETE CASCADE ON UPDATE CASCADE,
    status                  text         NOT NULL DEFAULT 'queued' CHECK (status IN ('queued','running','ready','failed','expired')),
    file_url                text,
    expires_at              timestamptz,
    completed_at            timestamptz,
    created_at              timestamptz  NOT NULL DEFAULT now(),
    updated_at              timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT chk_data_export_requests_ready CHECK (status <> 'ready' OR (file_url IS NOT NULL AND expires_at IS NOT NULL))
);
CREATE INDEX idx_data_export_requests_customer_id ON data_export_requests (customer_id, created_at DESC);

-- Admin › Customers: staff-only notes (never returned by customer APIs).
CREATE TABLE customer_notes (
    id                      bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id             bigint       NOT NULL REFERENCES customer_profiles (id) ON DELETE CASCADE ON UPDATE CASCADE,
    body                    text         NOT NULL CHECK (length(body) BETWEEN 1 AND 2000),
    staff_member_id         bigint       NOT NULL,                       -- → dm_identity.staff_members.id
    staff_name              text         NOT NULL,                       -- "by" as it was when written
    created_at              timestamptz  NOT NULL DEFAULT now(),
    updated_at              timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_customer_notes_customer_id ON customer_notes (customer_id, created_at DESC);

-- ---------------------------------------------------------------------
-- View: current consent state per customer (GET /me, checkout prefill).
-- ---------------------------------------------------------------------
CREATE VIEW customer_consent_states AS
SELECT c.id AS customer_id,
       (SELECT is_granted FROM consents x WHERE x.customer_id = c.id AND x.purpose = 'pdpa'      ORDER BY created_at DESC LIMIT 1) AS pdpa_granted,
       (SELECT is_granted FROM consents x WHERE x.customer_id = c.id AND x.purpose = 'marketing' ORDER BY created_at DESC LIMIT 1) AS marketing_granted,
       (SELECT max(created_at) FROM consents x WHERE x.customer_id = c.id) AS updated_at
  FROM customer_profiles c;

SELECT attach_updated_at_triggers();
