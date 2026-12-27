-- =====================================================================
-- dm_order · order-service
-- APIs: POST /orders, POST /checkout/validate, GET /me/orders,
--       GET /orders/:id, /orders/:id/track|cancel|reorder|receipt,
--       /admin/orders (get, list, status, adjust, notes, e-invoice,
--       driver, packing slip)
-- Order lines copy the product name, size, options and prices at the
-- moment of purchase: they are historical facts, not duplicates of the
-- catalogue, so later catalogue edits never change a past order.
-- =====================================================================

CREATE TABLE orders (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_number            citext        NOT NULL UNIQUE CHECK (order_number ~ '^DM-[0-9]{6,}$'),   -- API Order.id "DM-888805"
    customer_id             bigint,                                    -- → dm_customer.customer_profiles.id; NULL = guest
    contact_name            text          NOT NULL,
    contact_email           citext        NOT NULL CHECK (contact_email ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$'),
    contact_phone           text          NOT NULL,
    language_code           text          NOT NULL DEFAULT 'en' CHECK (language_code IN ('en','zh','ms')),
    status                  text          NOT NULL DEFAULT 'pending_payment' CHECK (status IN
                            ('pending_payment','ordered','confirmed','packed','in_transit','delivered','canceled')),
    status_changed_at       timestamptz   NOT NULL DEFAULT now(),
    payment_method          text          NOT NULL CHECK (payment_method IN ('fpx','card','ewallet','cod')),
    payment_provider        text,                                      -- "Maybank2u", "tng", "Visa •••• 4242"
    payment_status          text          NOT NULL DEFAULT 'unpaid' CHECK (payment_status IN
                            ('unpaid','paid','cod_due','cod_collected','partially_refunded','refunded','failed')),
    paid_at                 timestamptz,
    currency                char(3)       NOT NULL DEFAULT 'MYR' CHECK (currency = 'MYR'),
    -- totals agreed at checkout: total = subtotal − coupon − promotions + shipping − shipping_discount + sst − points − wallet
    subtotal_amount         numeric(12,2) NOT NULL CHECK (subtotal_amount >= 0),
    coupon_code             citext,
    coupon_discount         numeric(12,2) NOT NULL DEFAULT 0 CHECK (coupon_discount >= 0),
    promotion_discount      numeric(12,2) NOT NULL DEFAULT 0 CHECK (promotion_discount >= 0),
    shipping_fee            numeric(12,2) NOT NULL DEFAULT 0 CHECK (shipping_fee >= 0),
    shipping_discount       numeric(12,2) NOT NULL DEFAULT 0 CHECK (shipping_discount >= 0),
    sst_amount              numeric(12,2) NOT NULL DEFAULT 0 CHECK (sst_amount >= 0),
    points_redeemed         integer       NOT NULL DEFAULT 0 CHECK (points_redeemed >= 0),
    points_discount         numeric(12,2) NOT NULL DEFAULT 0 CHECK (points_discount >= 0),
    wallet_amount           numeric(12,2) NOT NULL DEFAULT 0 CHECK (wallet_amount >= 0),
    total_amount            numeric(12,2) NOT NULL CHECK (total_amount >= 0),
    weight_hold_amount      numeric(12,2) NOT NULL DEFAULT 0 CHECK (weight_hold_amount >= 0),   -- authorised, not charged
    is_hold_released        boolean       NOT NULL DEFAULT false,
    final_amount            numeric(12,2) CHECK (final_amount >= 0),   -- after weighing
    points_to_earn          integer       NOT NULL DEFAULT 0 CHECK (points_to_earn >= 0),  -- earn rule applied at checkout
    substitution_preference text          NOT NULL DEFAULT 'similar' CHECK (substitution_preference IN ('similar','call','refund')),
    customer_note           text          CHECK (length(customer_note) <= 500),
    pdpa_consent            boolean       NOT NULL CHECK (pdpa_consent),   -- CONSENT_REQUIRED (400)
    marketing_consent       boolean       NOT NULL DEFAULT false,
    cancel_reason           text,
    quote_id                uuid,
    idempotency_key         text          UNIQUE,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT chk_orders_total CHECK (total_amount = subtotal_amount - coupon_discount - promotion_discount
                                       + shipping_fee - shipping_discount + sst_amount - points_discount - wallet_amount),
    CONSTRAINT chk_orders_paid CHECK (payment_status <> 'paid' OR paid_at IS NOT NULL),
    CONSTRAINT chk_orders_canceled CHECK (status <> 'canceled' OR cancel_reason IS NOT NULL)
);
CREATE INDEX idx_orders_customer_id ON orders (customer_id, created_at DESC) WHERE customer_id IS NOT NULL;   -- My orders
CREATE INDEX idx_orders_open_stage ON orders (status, status_changed_at)
    WHERE status IN ('ordered','confirmed','packed','in_transit');                                          -- ops board, lagging
CREATE INDEX idx_orders_contact_email ON orders (contact_email);                                            -- guest tracking
CREATE INDEX idx_orders_contact_phone ON orders (contact_phone);
CREATE INDEX idx_orders_created_at ON orders USING brin (created_at);                                       -- date-range reports
CREATE INDEX idx_orders_pending_payment ON orders (created_at) WHERE status = 'pending_payment';            -- payment timeout job

CREATE TABLE order_items (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id                bigint        NOT NULL REFERENCES orders (id) ON DELETE CASCADE ON UPDATE CASCADE,
    line_number             smallint      NOT NULL CHECK (line_number >= 0),   -- API items[index]
    product_id              bigint        NOT NULL,                    -- → dm_catalog.products.id
    variant_id              bigint        NOT NULL,                    -- → dm_catalog.product_variants.id
    product_slug            citext        NOT NULL,                    -- API OrderItem.productId
    sku                     citext        NOT NULL,
    product_name            text          NOT NULL,
    variant_label           text          NOT NULL,                    -- "500 g"
    image_url               text,
    quantity                integer       NOT NULL CHECK (quantity BETWEEN 1 AND 99),
    unit_price              numeric(12,2) NOT NULL CHECK (unit_price >= 0),
    unit_options_price      numeric(12,2) NOT NULL DEFAULT 0 CHECK (unit_options_price >= 0),
    discount_amount         numeric(12,2) NOT NULL DEFAULT 0 CHECK (discount_amount >= 0),
    tax_class               text          NOT NULL CHECK (tax_class IN ('exempt','sst')),
    tax_rate_percent        numeric(5,2)  NOT NULL CHECK (tax_rate_percent BETWEEN 0 AND 100),
    tax_amount              numeric(12,2) NOT NULL DEFAULT 0 CHECK (tax_amount >= 0),
    line_total              numeric(12,2) NOT NULL CHECK (line_total >= 0),
    is_weighed              boolean       NOT NULL DEFAULT false,
    estimated_grams         integer       CHECK (estimated_grams > 0),
    actual_grams            integer       CHECK (actual_grams >= 0),
    final_line_total        numeric(12,2) CHECK (final_line_total >= 0),
    substitution_preference text          NOT NULL CHECK (substitution_preference IN ('similar','call','refund')),
    outcome                 text          NOT NULL DEFAULT 'pending' CHECK (outcome IN ('pending','as_ordered','substituted','unavailable')),
    substitute_name         text,
    is_reviewed             boolean       NOT NULL DEFAULT false,      -- hides "Rate & review"
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_order_items_line UNIQUE (order_id, line_number),
    CONSTRAINT chk_order_items_line_total CHECK (line_total = (unit_price + unit_options_price) * quantity - discount_amount),
    CONSTRAINT chk_order_items_weighed CHECK (NOT is_weighed OR estimated_grams IS NOT NULL),
    CONSTRAINT chk_order_items_substitute CHECK (outcome <> 'substituted' OR substitute_name IS NOT NULL)
);
CREATE INDEX idx_order_items_product_id ON order_items (product_id);       -- "verified buyer", reorder, reports
CREATE INDEX idx_order_items_variant_id ON order_items (variant_id);

-- Chosen options per line (cut, packaging, sauces) with the price paid.
CREATE TABLE order_item_options (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_item_id           bigint        NOT NULL REFERENCES order_items (id) ON DELETE CASCADE ON UPDATE CASCADE,
    option_group_code       citext        NOT NULL,                    -- 'cutting' (the cut), 'packaging', 'sauces'
    option_choice_code      citext        NOT NULL,
    option_name             text          NOT NULL,                    -- "Fillet"
    price                   numeric(12,2) NOT NULL DEFAULT 0 CHECK (price >= 0),
    created_at              timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_order_item_options_choice UNIQUE (order_item_id, option_group_code, option_choice_code)
);
COMMENT ON TABLE order_item_options IS 'APPEND-ONLY: options as purchased';

-- Status history (tracking timeline). Partitioned by month.
CREATE TABLE order_status_history (
    id                      bigint        GENERATED ALWAYS AS IDENTITY,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    order_id                bigint        NOT NULL REFERENCES orders (id) ON DELETE CASCADE ON UPDATE CASCADE,
    from_status             text,
    to_status               text          NOT NULL CHECK (to_status IN ('pending_payment','ordered','confirmed','packed','in_transit','delivered','canceled')),
    actor_type              text          NOT NULL CHECK (actor_type IN ('customer','staff','system','driver')),   -- history.by
    actor_id                bigint,
    actor_name              text,
    note                    text,                                      -- shown to the customer
    PRIMARY KEY (id, created_at)
) PARTITION BY RANGE (created_at);
CREATE INDEX idx_order_status_history_order_id ON order_status_history (order_id, created_at);
COMMENT ON TABLE order_status_history IS 'APPEND-ONLY: order status history';

-- Delivery or pickup chosen at checkout (1:1). Live tracking lives in dm_delivery.
CREATE TABLE order_fulfillments (
    order_id                bigint        PRIMARY KEY REFERENCES orders (id) ON DELETE CASCADE ON UPDATE CASCADE,
    fulfillment_type        text          NOT NULL CHECK (fulfillment_type IN ('delivery','pickup')),
    delivery_method         text          NOT NULL CHECK (delivery_method IN ('standard','express','scheduled','special','pickup')),
    zone_code               text,
    delivery_date           date,
    slot_label              text,                                      -- "Morning (9 am – 1 pm)"
    recipient_name          text,
    recipient_phone         text,
    address_line1           text,
    address_line2           text,
    city                    text,
    state                   text,
    postcode                char(5)       CHECK (postcode ~ '^[0-9]{5}$'),
    delivery_notes          text,
    pickup_store_code       citext,
    shipment_id             bigint,                                    -- → dm_delivery.shipments.id
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT chk_order_fulfillments_type CHECK ((fulfillment_type = 'pickup') = (delivery_method = 'pickup')),
    CONSTRAINT chk_order_fulfillments_address CHECK (fulfillment_type = 'pickup'
        OR (recipient_name IS NOT NULL AND address_line1 IS NOT NULL AND city IS NOT NULL AND postcode IS NOT NULL)),
    CONSTRAINT chk_order_fulfillments_pickup CHECK (fulfillment_type = 'delivery' OR pickup_store_code IS NOT NULL),
    CONSTRAINT chk_order_fulfillments_slot CHECK (delivery_method NOT IN ('scheduled','special','pickup')
        OR (delivery_date IS NOT NULL AND slot_label IS NOT NULL))
);
CREATE INDEX idx_order_fulfillments_day ON order_fulfillments (delivery_date, delivery_method, zone_code);   -- picking & routes

-- Special-delivery handling requests (clean, ice, call, gift).
CREATE TABLE order_fulfillment_handling (
    order_id                bigint        NOT NULL REFERENCES order_fulfillments (order_id) ON DELETE CASCADE ON UPDATE CASCADE,
    handling_code           citext        NOT NULL,                    -- → dm_delivery.handling_options.code
    created_at              timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (order_id, handling_code)
);

-- Packing adjustments (POST /admin/orders/:id/adjust) and goodwill changes.
CREATE TABLE order_adjustments (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id                bigint        NOT NULL REFERENCES orders (id) ON DELETE CASCADE ON UPDATE CASCADE,
    order_item_id           bigint        REFERENCES order_items (id) ON DELETE SET NULL ON UPDATE CASCADE,
    amount                  numeric(12,2) NOT NULL CHECK (amount <> 0),      -- negative = customer is owed money
    charged_from_hold       numeric(12,2) NOT NULL DEFAULT 0 CHECK (charged_from_hold >= 0),
    settlement              text          NOT NULL CHECK (settlement IN ('refund','hold_capture','cod_amount','none')),
    note                    text          NOT NULL,
    staff_member_id         bigint,                                    -- → dm_identity.staff_members.id
    staff_name              text,
    created_at              timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX idx_order_adjustments_order_id ON order_adjustments (order_id);
CREATE INDEX idx_order_adjustments_order_item_id ON order_adjustments (order_item_id) WHERE order_item_id IS NOT NULL;
COMMENT ON TABLE order_adjustments IS 'APPEND-ONLY: packing adjustments';

-- Savings shown on the receipt (Totals.promotions).
CREATE TABLE order_discounts (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id                bigint        NOT NULL REFERENCES orders (id) ON DELETE CASCADE ON UPDATE CASCADE,
    source                  text          NOT NULL CHECK (source IN ('promotion','coupon')),
    reference_code          citext        NOT NULL,                    -- promotion slug / coupon code
    name                    text          NOT NULL,
    amount                  numeric(12,2) NOT NULL CHECK (amount >= 0),
    created_at              timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_order_discounts_source UNIQUE (order_id, source, reference_code)
);
COMMENT ON TABLE order_discounts IS 'APPEND-ONLY: discounts applied at checkout';

-- Staff notes (POST /admin/orders/:id/notes).
CREATE TABLE order_notes (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id                bigint        NOT NULL REFERENCES orders (id) ON DELETE CASCADE ON UPDATE CASCADE,
    body                    text          NOT NULL CHECK (length(body) BETWEEN 1 AND 2000),
    staff_member_id         bigint        NOT NULL,                    -- → dm_identity.staff_members.id
    staff_name              text          NOT NULL,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX idx_order_notes_order_id ON order_notes (order_id, created_at);

-- LHDN MyInvois e-Invoice per order.
CREATE TABLE einvoice_requests (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id                bigint        NOT NULL UNIQUE REFERENCES orders (id) ON DELETE CASCADE ON UPDATE CASCADE,
    buyer_name              text          NOT NULL,
    tin_encrypted           bytea         NOT NULL,
    id_number_encrypted     bytea         NOT NULL,
    buyer_email             citext        NOT NULL,
    billing_address         text          NOT NULL,
    status                  text          NOT NULL DEFAULT 'requested' CHECK (status IN ('requested','submitted','issued','rejected','cancelled')),
    uin                     text          UNIQUE,                      -- "LHDN-1795466123"
    qr_url                  text,
    attempts                smallint      NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    last_error              text,
    issued_at               timestamptz,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT chk_einvoice_requests_issued CHECK (status <> 'issued' OR (uin IS NOT NULL AND issued_at IS NOT NULL))
);
CREATE INDEX idx_einvoice_requests_pending ON einvoice_requests (created_at) WHERE status IN ('requested','submitted');

-- Generated PDFs (receipt, packing slip, e-invoice).
CREATE TABLE order_documents (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id                bigint        NOT NULL REFERENCES orders (id) ON DELETE CASCADE ON UPDATE CASCADE,
    document_type           text          NOT NULL CHECK (document_type IN ('receipt','packing_slip','einvoice')),
    storage_key             text          NOT NULL UNIQUE,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_order_documents_type UNIQUE (order_id, document_type)
);

-- Checkout saga state, resumable after a crash.
CREATE TABLE checkout_sagas (
    id                      bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id                bigint        NOT NULL UNIQUE REFERENCES orders (id) ON DELETE CASCADE ON UPDATE CASCADE,
    current_step            text          NOT NULL CHECK (current_step IN ('started','slot_held','stock_reserved','rewards_held',
                                                     'awaiting_payment','committing','completed','compensating','failed')),
    state                   text          NOT NULL DEFAULT 'running' CHECK (state IN ('running','completed','failed')),
    deadline_at             timestamptz   NOT NULL,
    last_error              text,
    created_at              timestamptz   NOT NULL DEFAULT now(),
    updated_at              timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX idx_checkout_sagas_due ON checkout_sagas (deadline_at) WHERE state = 'running';

-- ---------------------------------------------------------------------
-- Views used by the UI
-- ---------------------------------------------------------------------
-- GET /me/orders and the admin list (OrderSummary).
CREATE VIEW order_summaries AS
SELECT o.id, o.order_number, o.customer_id, o.created_at, o.status, o.payment_status,
       CASE WHEN o.status = 'canceled' THEN 'canceled'
            WHEN o.status = 'delivered' THEN 'delivered'
            WHEN o.status = 'in_transit' THEN 'shipping'
            WHEN o.payment_status IN ('unpaid','failed') AND o.payment_method <> 'cod' THEN 'unpaid'
            ELSE 'processing' END AS customer_status,
       (SELECT coalesce(sum(i.quantity), 0) FROM order_items i WHERE i.order_id = o.id) AS item_count,
       o.total_amount, COALESCE(o.final_amount, o.total_amount) AS amount_due,
       f.delivery_method, f.delivery_date, f.slot_label,
       o.status IN ('pending_payment','ordered','confirmed') AS can_cancel,
       (SELECT max(h.created_at) FROM order_status_history h WHERE h.order_id = o.id AND h.to_status = 'delivered') AS delivered_at
  FROM orders o
  LEFT JOIN order_fulfillments f ON f.order_id = o.id;

-- Order lines with their cut and add-ons flattened (order detail, receipt, packing slip).
CREATE VIEW order_item_details AS
SELECT i.id, i.order_id, i.line_number, i.product_slug, i.product_name, i.variant_label, i.image_url,
       (SELECT o.option_name FROM order_item_options o WHERE o.order_item_id = i.id AND o.option_group_code = 'cutting' LIMIT 1) AS cut,
       ARRAY(SELECT o.option_name FROM order_item_options o
              WHERE o.order_item_id = i.id AND o.option_group_code <> 'cutting' ORDER BY o.id) AS addons,
       i.quantity, i.unit_price, i.unit_options_price, i.line_total, i.is_weighed, i.estimated_grams, i.actual_grams,
       i.final_line_total, i.substitution_preference, i.outcome, i.substitute_name, i.is_reviewed
  FROM order_items i;

SELECT attach_updated_at_triggers();
SELECT ensure_partitions();
