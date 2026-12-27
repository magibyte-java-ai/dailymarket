-- =====================================================================
-- dm_delivery · delivery-service
-- APIs: GET /locations, /delivery/quote, /delivery/calendar,
--       /delivery/slots, /pickup-stores, GET/PUT /admin/delivery-settings,
--       PUT /admin/orders/:id/driver, tracking for /orders/:id/track
-- Live driver GPS is kept in Redis (expires after 2 h), not here.
-- =====================================================================

-- DeliverySettings.config (single row).
CREATE TABLE delivery_settings (
    id                      smallint      PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    timezone                text          NOT NULL DEFAULT 'Asia/Kuala_Lumpur',
    booking_window_days     smallint      NOT NULL DEFAULT 45 CHECK (booking_window_days BETWEEN 1 AND 180),
    order_cutoff_hour       smallint      NOT NULL DEFAULT 14 CHECK (order_cutoff_hour BETWEEN 0 AND 23),
    express_cutoff_hour     smallint      NOT NULL DEFAULT 16 CHECK (express_cutoff_hour BETWEEN 0 AND 23),
    special_days_ahead      smallint      NOT NULL DEFAULT 7  CHECK (special_days_ahead BETWEEN 1 AND 60),
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now()
);

-- standard, express, scheduled, special, pickup
CREATE TABLE delivery_methods (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                    citext        NOT NULL UNIQUE CHECK (code IN ('standard','express','scheduled','special','pickup')),
    method_group            text          NOT NULL CHECK (method_group IN ('delivery','collect')),
    name                    text          NOT NULL,                    -- "Normal Delivery"
    description             text,
    base_fee                numeric(12,2) NOT NULL DEFAULT 0 CHECK (base_fee >= 0),   -- before a postcode is known
    free_delivery_threshold numeric(12,2) CHECK (free_delivery_threshold > 0),
    is_enabled              boolean       NOT NULL DEFAULT true,       -- "Keep at least one delivery option on"
    sort_order              integer       NOT NULL DEFAULT 0,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now()
);

CREATE TABLE delivery_zones (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                    citext        NOT NULL UNIQUE,             -- "A"
    name                    text          NOT NULL,                    -- "KL City Centre"
    areas                   text,                                      -- "KLCC, Bukit Bintang, …"
    free_delivery_threshold numeric(12,2) CHECK (free_delivery_threshold > 0),
    lead_days               smallint      NOT NULL DEFAULT 1 CHECK (lead_days BETWEEN 0 AND 14),
    boundary                polygon,                                   -- optional precise area
    is_active               boolean       NOT NULL DEFAULT true,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now()
);

-- Weekdays a zone is served (0 = Sunday).
CREATE TABLE delivery_zone_days (
    zone_id                 bigint        NOT NULL REFERENCES delivery_zones (id) ON DELETE CASCADE ON UPDATE CASCADE,
    weekday                 smallint      NOT NULL CHECK (weekday BETWEEN 0 AND 6),
    created_at              timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (zone_id, weekday)
);

-- Postcode ranges; the exclusion constraint stops a postcode belonging to two zones.
CREATE TABLE zone_postcode_ranges (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    zone_id                 bigint        NOT NULL REFERENCES delivery_zones (id) ON DELETE CASCADE ON UPDATE CASCADE,
    postcode_range          int4range     NOT NULL CHECK (lower(postcode_range) >= 1000 AND upper(postcode_range) <= 100000),
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT excl_zone_postcode_ranges_overlap EXCLUDE USING gist (postcode_range WITH &&)
);
CREATE INDEX idx_zone_postcode_ranges_zone_id ON zone_postcode_ranges (zone_id);
-- Postcode → zone (OUT_OF_AREA when none): WHERE postcode_range @> 50480 uses the exclusion constraint's GiST index.

-- Per-zone fee for each method; no row = method not offered in that zone.
CREATE TABLE zone_method_fees (
    zone_id                 bigint        NOT NULL REFERENCES delivery_zones (id) ON DELETE CASCADE ON UPDATE CASCADE,
    delivery_method_id      bigint        NOT NULL REFERENCES delivery_methods (id) ON DELETE CASCADE ON UPDATE CASCADE,
    fee                     numeric(12,2) NOT NULL CHECK (fee >= 0),
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (zone_id, delivery_method_id)
);
CREATE INDEX idx_zone_method_fees_method_id ON zone_method_fees (delivery_method_id);

-- GET /locations?q=mont
CREATE TABLE locations (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name                    text          NOT NULL,                    -- "Mont Kiara"
    area                    text          NOT NULL,                    -- "Kuala Lumpur"
    postcode                char(5)       NOT NULL CHECK (postcode ~ '^[0-9]{5}$'),
    is_popular              boolean       NOT NULL DEFAULT false,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_locations_name_postcode UNIQUE (name, postcode)
);
CREATE INDEX idx_locations_search_trgm ON locations USING gin ((name || ' ' || area || ' ' || postcode) gin_trgm_ops);

-- Time windows per method: scheduled windows, special 2-hour slots, pickup slots.
CREATE TABLE time_slots (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    delivery_method_id      bigint        NOT NULL REFERENCES delivery_methods (id) ON DELETE CASCADE ON UPDATE CASCADE,
    label                   text          NOT NULL,                    -- "Morning (9 am – 1 pm)"
    starts_at               time          NOT NULL,
    ends_at                 time          NOT NULL,
    default_capacity        integer       NOT NULL DEFAULT 50 CHECK (default_capacity >= 0),   -- per zone per day
    sort_order              integer       NOT NULL DEFAULT 0,
    is_active               boolean       NOT NULL DEFAULT true,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_time_slots_label UNIQUE (delivery_method_id, label),
    CONSTRAINT chk_time_slots_range CHECK (ends_at > starts_at)
);

-- config.holidays and config.closures
CREATE TABLE blackout_dates (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    blackout_date           date          NOT NULL UNIQUE,
    blackout_type           text          NOT NULL CHECK (blackout_type IN ('holiday','closure')),
    reason                  text          NOT NULL,                    -- "Christmas Day"
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now()
);

-- Special-delivery handling requests (clean, ice, call, gift).
CREATE TABLE handling_options (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                    citext        NOT NULL UNIQUE,
    name                    text          NOT NULL,
    fee                     numeric(12,2) NOT NULL DEFAULT 0 CHECK (fee >= 0),
    sort_order              integer       NOT NULL DEFAULT 0,
    is_active               boolean       NOT NULL DEFAULT true,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now()
);

-- Capacity per zone, slot and day. booked_count is a counter (one short row lock per
-- booking, mirrored in Redis for the calendar); SLOT_FULL when it would pass capacity.
CREATE TABLE slot_capacities (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    zone_id                 bigint        NOT NULL REFERENCES delivery_zones (id) ON DELETE CASCADE ON UPDATE CASCADE,
    time_slot_id            bigint        NOT NULL REFERENCES time_slots (id) ON DELETE CASCADE ON UPDATE CASCADE,
    delivery_date           date          NOT NULL,
    capacity                integer       NOT NULL CHECK (capacity >= 0),
    booked_count            integer       NOT NULL DEFAULT 0 CHECK (booked_count >= 0),
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_slot_capacities_day UNIQUE (zone_id, time_slot_id, delivery_date),
    CONSTRAINT chk_slot_capacities_full CHECK (booked_count <= capacity)
) WITH (fillfactor = 80);
CREATE INDEX idx_slot_capacities_time_slot_id ON slot_capacities (time_slot_id);
CREATE INDEX idx_slot_capacities_calendar ON slot_capacities (zone_id, delivery_date);

CREATE TABLE slot_bookings (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    slot_capacity_id        bigint        NOT NULL REFERENCES slot_capacities (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    order_id                bigint        NOT NULL UNIQUE,             -- → dm_order.orders.id; retries are safe
    status                  text          NOT NULL DEFAULT 'held' CHECK (status IN ('held','confirmed','released')),
    expires_at              timestamptz   NOT NULL,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX idx_slot_bookings_slot_capacity_id ON slot_bookings (slot_capacity_id);
CREATE INDEX idx_slot_bookings_due ON slot_bookings (expires_at) WHERE status = 'held';

CREATE TABLE pickup_stores (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                    citext        NOT NULL UNIQUE,             -- "ara-damansara"
    inventory_store_id      bigint        NOT NULL UNIQUE,             -- → dm_inventory.stores.id
    name                    text          NOT NULL,
    address                 text          NOT NULL,
    opening_hours           text          NOT NULL,                    -- "Mon – Sun, 10am – 8pm"
    location                point,                                     -- (longitude, latitude) for "nearest store"
    is_active               boolean       NOT NULL DEFAULT true,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX idx_pickup_stores_location ON pickup_stores USING gist (location);

CREATE TABLE drivers (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id               uuid          NOT NULL DEFAULT gen_random_uuid() UNIQUE,   -- API "drv_…"
    full_name               text          NOT NULL,
    phone                   text          NOT NULL UNIQUE,
    vehicle                 text,                                      -- "Van · VKL 4821"
    photo_url               text,
    home_zone_id            bigint        REFERENCES delivery_zones (id) ON DELETE SET NULL ON UPDATE CASCADE,
    is_active               boolean       NOT NULL DEFAULT true,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX idx_drivers_home_zone_id ON drivers (home_zone_id);

-- Tracking { number, carrier, driver, collectionCode }
CREATE TABLE shipments (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id                bigint        NOT NULL UNIQUE,             -- → dm_order.orders.id
    order_number            citext        NOT NULL UNIQUE,             -- tracking page lookup without calling dm_order
    tracking_number         citext        NOT NULL UNIQUE CHECK (tracking_number ~ '^DM[XP][0-9]+$'),   -- DMX delivery / DMP pickup
    carrier                 text          NOT NULL DEFAULT 'DailyMarket Fleet',
    delivery_method_id      bigint        NOT NULL REFERENCES delivery_methods (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    pickup_store_id         bigint        REFERENCES pickup_stores (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    driver_id               bigint        REFERENCES drivers (id) ON DELETE SET NULL ON UPDATE CASCADE,
    collection_code         text,
    status                  text          NOT NULL DEFAULT 'created' CHECK (status IN
                            ('created','packed','out_for_delivery','ready_for_pickup','delivered','failed')),
    eta_from                timestamptz,
    eta_to                  timestamptz,
    proof_photo_url         text,
    delivered_at            timestamptz,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT chk_shipments_pickup CHECK ((pickup_store_id IS NULL) = (collection_code IS NULL)),
    CONSTRAINT chk_shipments_eta CHECK (eta_to IS NULL OR eta_from IS NULL OR eta_to >= eta_from),
    CONSTRAINT chk_shipments_delivered CHECK (status <> 'delivered' OR delivered_at IS NOT NULL)
);
CREATE INDEX idx_shipments_delivery_method_id ON shipments (delivery_method_id);
CREATE INDEX idx_shipments_pickup_store_id ON shipments (pickup_store_id) WHERE pickup_store_id IS NOT NULL;
CREATE INDEX idx_shipments_driver_active ON shipments (driver_id) WHERE status = 'out_for_delivery';

-- TrackingInfo.events. Partitioned by month.
CREATE TABLE tracking_events (
    id                      bigint        GENERATED ALWAYS AS IDENTITY,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    shipment_id             bigint        NOT NULL REFERENCES shipments (id) ON DELETE CASCADE ON UPDATE CASCADE,
    status                  text          NOT NULL,
    title                   text          NOT NULL,                    -- "Out for delivery"
    description             text          NOT NULL,                    -- "Ahmad Faizal (Van · VKL 4821) is on the way."
    PRIMARY KEY (id, created_at)
) PARTITION BY RANGE (created_at);
CREATE INDEX idx_tracking_events_shipment_id ON tracking_events (shipment_id, created_at);
COMMENT ON TABLE tracking_events IS 'APPEND-ONLY: shipment timeline';

-- ---------------------------------------------------------------------
-- View: GET /delivery/quote — every method a zone offers, with its fee.
-- Filter by postcode: WHERE postcode_range @> 50480
-- ---------------------------------------------------------------------
CREATE VIEW zone_delivery_options AS
SELECT z.id AS zone_id, z.code AS zone_code, z.name AS zone_name, r.postcode_range,
       m.code AS method_code, m.method_group, m.name AS method_name, f.fee,
       COALESCE(z.free_delivery_threshold, m.free_delivery_threshold) AS free_delivery_threshold,
       z.lead_days
  FROM delivery_zones z
  JOIN zone_postcode_ranges r ON r.zone_id = z.id
  JOIN zone_method_fees f ON f.zone_id = z.id
  JOIN delivery_methods m ON m.id = f.delivery_method_id
 WHERE z.is_active AND m.is_enabled;

SELECT attach_updated_at_triggers();
SELECT ensure_partitions();
