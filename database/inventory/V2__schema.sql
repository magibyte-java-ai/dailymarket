-- =====================================================================
-- dm_inventory · inventory-service
-- APIs: GET/PUT /admin/inventory, POST/DELETE /products/:id/notify,
--       stock checks in cart and checkout (OUT_OF_STOCK, MAX_QTY)
-- Packs keep stock per size (unit 'each'); weighed products keep one pool
-- per product in grams for all weights (variant_id NULL).
-- =====================================================================

CREATE TABLE stores (
    id                    bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                  citext       NOT NULL UNIQUE,              -- 'mont-kiara'
    name                  text         NOT NULL,
    store_type            text         NOT NULL CHECK (store_type IN ('store','warehouse','dark_store')),
    is_active             boolean      NOT NULL DEFAULT true,
    created_at            timestamptz  NOT NULL DEFAULT now(),
    updated_at            timestamptz  NOT NULL DEFAULT now()
);

-- Single-row settings (API meta.lowThreshold).
CREATE TABLE inventory_settings (
    id                    smallint     PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    low_stock_threshold   integer      NOT NULL DEFAULT 10 CHECK (low_stock_threshold >= 0),
    reservation_minutes   integer      NOT NULL DEFAULT 15 CHECK (reservation_minutes BETWEEN 1 AND 120),
    created_at            timestamptz  NOT NULL DEFAULT now(),
    updated_at            timestamptz  NOT NULL DEFAULT now()
);

-- Current stock. on_hand / reserved are counters updated atomically:
--   UPDATE stock_levels SET reserved_quantity = reserved_quantity + :qty
--    WHERE id = :id AND on_hand_quantity - reserved_quantity >= :qty;   -- 0 rows ⇒ OUT_OF_STOCK
-- (Kept as counters, not summed from reservations, so a reservation is one
--  short row lock even in a flash sale; stock_movements is the audit trail.)
CREATE TABLE stock_levels (
    id                    bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id              bigint       NOT NULL REFERENCES stores (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    product_id            bigint       NOT NULL,                     -- → dm_catalog.products.id
    variant_id            bigint,                                    -- → dm_catalog.product_variants.id; NULL = weighed pool
    unit                  text         NOT NULL CHECK (unit IN ('each','gram')),
    on_hand_quantity      integer      NOT NULL DEFAULT 0 CHECK (on_hand_quantity >= 0),
    reserved_quantity     integer      NOT NULL DEFAULT 0 CHECK (reserved_quantity >= 0),
    low_stock_threshold   integer      CHECK (low_stock_threshold >= 0),   -- NULL = inventory_settings default
    bucket_count          smallint     NOT NULL DEFAULT 1 CHECK (bucket_count BETWEEN 1 AND 64),   -- >1 = flash-sale buckets
    created_at            timestamptz  NOT NULL DEFAULT now(),
    updated_at            timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_stock_levels_item UNIQUE NULLS NOT DISTINCT (store_id, product_id, variant_id),
    CONSTRAINT chk_stock_levels_reserved CHECK (reserved_quantity <= on_hand_quantity),
    CONSTRAINT chk_stock_levels_unit CHECK ((unit = 'gram') = (variant_id IS NULL))
) WITH (fillfactor = 80);   -- room for HOT updates on this hot table
CREATE INDEX idx_stock_levels_product_id ON stock_levels (product_id);
CREATE INDEX idx_stock_levels_variant_id ON stock_levels (variant_id) WHERE variant_id IS NOT NULL;
CREATE INDEX idx_stock_levels_out ON stock_levels (store_id) WHERE on_hand_quantity - reserved_quantity <= 0;

-- Flash-sale buckets spread one hot row over N rows (bucket = hash(order_id) % N).
CREATE TABLE stock_buckets (
    id                    bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    stock_level_id        bigint       NOT NULL REFERENCES stock_levels (id) ON DELETE CASCADE ON UPDATE CASCADE,
    bucket_number         smallint     NOT NULL CHECK (bucket_number >= 0),
    on_hand_quantity      integer      NOT NULL CHECK (on_hand_quantity >= 0),
    reserved_quantity     integer      NOT NULL DEFAULT 0 CHECK (reserved_quantity >= 0),
    created_at            timestamptz  NOT NULL DEFAULT now(),
    updated_at            timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_stock_buckets_number UNIQUE (stock_level_id, bucket_number),
    CONSTRAINT chk_stock_buckets_reserved CHECK (reserved_quantity <= on_hand_quantity)
) WITH (fillfactor = 80);

-- One reservation per order line; a job releases 'held' rows after expires_at.
CREATE TABLE stock_reservations (
    id                    bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    stock_level_id        bigint       NOT NULL REFERENCES stock_levels (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    order_id              bigint       NOT NULL,                     -- → dm_order.orders.id
    order_item_id         bigint       NOT NULL UNIQUE,              -- → dm_order.order_items.id; retries can't double-reserve
    bucket_number         smallint,
    quantity              integer      NOT NULL CHECK (quantity > 0),   -- units or grams
    status                text         NOT NULL DEFAULT 'held' CHECK (status IN ('held','committed','released')),
    expires_at            timestamptz  NOT NULL,
    created_at            timestamptz  NOT NULL DEFAULT now(),
    updated_at            timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_stock_reservations_stock_level_id ON stock_reservations (stock_level_id);
CREATE INDEX idx_stock_reservations_order_id ON stock_reservations (order_id);
CREATE INDEX idx_stock_reservations_due ON stock_reservations (expires_at) WHERE status = 'held';

-- Every physical change (PUT /admin/inventory { stock, reason }). Partitioned by month.
CREATE TABLE stock_movements (
    id                    bigint       GENERATED ALWAYS AS IDENTITY,
    created_at            timestamptz  NOT NULL DEFAULT now(),
    stock_level_id        bigint       NOT NULL REFERENCES stock_levels (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    quantity_change       integer      NOT NULL CHECK (quantity_change <> 0),
    on_hand_after         integer      NOT NULL CHECK (on_hand_after >= 0),
    reason                text         NOT NULL CHECK (reason IN ('receive','sale','adjust','waste','count','return')),
    note                  text,                                      -- "Restock from supplier"
    reference             text,                                      -- order number / PO number
    staff_member_id       bigint,                                    -- → dm_identity.staff_members.id
    PRIMARY KEY (id, created_at)
) PARTITION BY RANGE (created_at);
CREATE INDEX idx_stock_movements_stock_level_id ON stock_movements (stock_level_id, created_at DESC);
COMMENT ON TABLE stock_movements IS 'APPEND-ONLY: stock journal';

-- "Notify me when back in stock".
CREATE TABLE stock_alerts (
    id                    bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id           bigint       NOT NULL,                     -- → dm_customer.customer_profiles.id
    product_id            bigint       NOT NULL,                     -- → dm_catalog.products.id
    notified_at           timestamptz,
    created_at            timestamptz  NOT NULL DEFAULT now(),
    updated_at            timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_stock_alerts_subscription UNIQUE (customer_id, product_id)
);
CREATE INDEX idx_stock_alerts_waiting ON stock_alerts (product_id) WHERE notified_at IS NULL;

CREATE TABLE stock_alert_channels (
    stock_alert_id        bigint       NOT NULL REFERENCES stock_alerts (id) ON DELETE CASCADE ON UPDATE CASCADE,
    channel               text         NOT NULL CHECK (channel IN ('email','sms','whatsapp','push')),
    created_at            timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (stock_alert_id, channel)
);

-- ---------------------------------------------------------------------
-- View: GET /admin/inventory (available, low flag, customers waiting).
-- ---------------------------------------------------------------------
CREATE VIEW stock_availability AS
SELECT l.id AS stock_level_id, s.code AS store_code, l.product_id, l.variant_id, l.unit,
       l.on_hand_quantity, l.reserved_quantity,
       l.on_hand_quantity - l.reserved_quantity AS available_quantity,
       (l.on_hand_quantity - l.reserved_quantity) <= COALESCE(l.low_stock_threshold, st.low_stock_threshold) AS is_low,
       (SELECT count(*) FROM stock_alerts a WHERE a.product_id = l.product_id AND a.notified_at IS NULL) AS customers_waiting,
       l.updated_at
  FROM stock_levels l
  JOIN stores s ON s.id = l.store_id
 CROSS JOIN inventory_settings st;

SELECT attach_updated_at_triggers();
SELECT ensure_partitions();
