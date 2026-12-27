-- =====================================================================
-- dm_pricing · pricing-promo-service
-- APIs: GET /promotions (promo codes), POST/DELETE /cart/promo,
--       GET /catalog/promotions, /admin/coupons, /admin/promotions,
--       SST in checkout totals
-- =====================================================================

-- Promo codes (API Promo / Coupon).
CREATE TABLE coupons (
    id                    bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                  citext        NOT NULL UNIQUE CHECK (code ~ '^[A-Za-z0-9]{3,20}$'),   -- CODE_TAKEN (409)
    title                 text          NOT NULL,                     -- "10% Off. Weekly Saver"
    label                 text          NOT NULL,                     -- "10% off your basket"
    discount_type         text          NOT NULL CHECK (discount_type IN ('percent','fixed','freeship')),
    discount_value        numeric(10,2) NOT NULL DEFAULT 0 CHECK (discount_value >= 0),  -- % for percent, RM for fixed
    max_discount          numeric(12,2) CHECK (max_discount > 0),
    min_spend             numeric(12,2) NOT NULL DEFAULT 0 CHECK (min_spend >= 0),
    max_uses_per_customer integer       NOT NULL DEFAULT 1 CHECK (max_uses_per_customer > 0),
    max_uses_total        integer       CHECK (max_uses_total > 0),
    is_first_order_only   boolean       NOT NULL DEFAULT false,
    starts_on             date,
    expires_on            date          NOT NULL,                     -- last valid day (inclusive, MYT)
    is_built_in           boolean       NOT NULL DEFAULT false,       -- BUILT_IN (409) on delete
    is_active             boolean       NOT NULL DEFAULT true,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT chk_coupons_value CHECK (
         (discount_type = 'percent'  AND discount_value > 0 AND discount_value <= 100)
      OR (discount_type = 'fixed'    AND discount_value > 0)
      OR (discount_type = 'freeship' AND discount_value = 0)),
    CONSTRAINT chk_coupons_dates CHECK (starts_on IS NULL OR expires_on >= starts_on)
);
CREATE INDEX idx_coupons_live ON coupons (expires_on) WHERE is_active;

CREATE TABLE coupon_translations (
    coupon_id             bigint        NOT NULL REFERENCES coupons (id) ON DELETE CASCADE ON UPDATE CASCADE,
    language_code         text          NOT NULL CHECK (language_code IN ('zh','ms')),
    title                 text          NOT NULL,
    label                 text          NOT NULL,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (coupon_id, language_code)
);

-- One row per order that used a code; usage limits are enforced by trigger.
CREATE TABLE coupon_redemptions (
    id                    bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    coupon_id             bigint        NOT NULL REFERENCES coupons (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    order_id              bigint        NOT NULL,                     -- → dm_order.orders.id
    customer_id           bigint        NOT NULL,                     -- → dm_customer.customer_profiles.id
    discount_amount       numeric(12,2) NOT NULL CHECK (discount_amount >= 0),
    status                text          NOT NULL DEFAULT 'held' CHECK (status IN ('held','committed','released')),
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_coupon_redemptions_order UNIQUE (coupon_id, order_id)   -- saga retries are safe
);
CREATE INDEX idx_coupon_redemptions_usage ON coupon_redemptions (coupon_id, customer_id) WHERE status <> 'released';

-- PROMO_USED_UP (422): per-customer and total limits, checked under a row lock on the coupon.
CREATE OR REPLACE FUNCTION enforce_coupon_limits() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE c coupons%ROWTYPE; used_by_customer integer; used_total integer;
BEGIN
  IF NEW.status = 'released' THEN RETURN NEW; END IF;
  SELECT * INTO c FROM coupons WHERE id = NEW.coupon_id FOR UPDATE;
  SELECT count(*) FILTER (WHERE customer_id = NEW.customer_id), count(*)
    INTO used_by_customer, used_total
    FROM coupon_redemptions
   WHERE coupon_id = NEW.coupon_id AND status <> 'released' AND id IS DISTINCT FROM NEW.id;
  IF used_by_customer >= c.max_uses_per_customer THEN
    RAISE EXCEPTION 'PROMO_USED_UP: % already used % time(s) by this customer', c.code, used_by_customer USING ERRCODE = 'check_violation';
  END IF;
  IF c.max_uses_total IS NOT NULL AND used_total >= c.max_uses_total THEN
    RAISE EXCEPTION 'PROMO_USED_UP: % has no uses left', c.code USING ERRCODE = 'check_violation';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER trg_coupon_redemptions_limits BEFORE INSERT OR UPDATE OF status ON coupon_redemptions
FOR EACH ROW EXECUTE FUNCTION enforce_coupon_limits();

-- Automatic promotions (API: type percent | bxgy | threshold).
CREATE TABLE promotions (
    id                    bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    slug                  citext        NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9-]+$'),   -- API id "flash-shellfish"
    name                  text          NOT NULL,
    badge                 text,                                       -- "-15% Flash"
    promotion_type        text          NOT NULL CHECK (promotion_type IN ('percent','bxgy','threshold')),
    percent_off           numeric(5,2)  CHECK (percent_off > 0 AND percent_off <= 100),
    amount_off            numeric(12,2) CHECK (amount_off > 0),
    min_spend             numeric(12,2) NOT NULL DEFAULT 0 CHECK (min_spend >= 0),
    buy_quantity          smallint      CHECK (buy_quantity > 0),
    get_quantity          smallint      CHECK (get_quantity > 0),
    category_id           bigint,                                     -- → dm_catalog.categories.id (NULL = basket / listed products)
    priority              integer       NOT NULL DEFAULT 100,
    starts_at             timestamptz   NOT NULL,
    ends_at               timestamptz   NOT NULL,
    is_active             boolean       NOT NULL DEFAULT true,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT chk_promotions_window CHECK (ends_at > starts_at),
    CONSTRAINT chk_promotions_shape CHECK (
         (promotion_type = 'percent'   AND percent_off IS NOT NULL)
      OR (promotion_type = 'bxgy'      AND buy_quantity IS NOT NULL AND get_quantity IS NOT NULL)
      OR (promotion_type = 'threshold' AND amount_off IS NOT NULL AND min_spend > 0))
);
CREATE INDEX idx_promotions_live ON promotions (starts_at, ends_at) WHERE is_active;
CREATE INDEX idx_promotions_category_id ON promotions (category_id) WHERE category_id IS NOT NULL;

CREATE TABLE promotion_products (
    promotion_id          bigint        NOT NULL REFERENCES promotions (id) ON DELETE CASCADE ON UPDATE CASCADE,
    product_id            bigint        NOT NULL,                     -- → dm_catalog.products.id
    created_at            timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (promotion_id, product_id)
);
CREATE INDEX idx_promotion_products_product_id ON promotion_products (product_id);

CREATE TABLE promotion_translations (
    promotion_id          bigint        NOT NULL REFERENCES promotions (id) ON DELETE CASCADE ON UPDATE CASCADE,
    language_code         text          NOT NULL CHECK (language_code IN ('zh','ms')),
    name                  text          NOT NULL,
    badge                 text,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (promotion_id, language_code)
);

-- SST rates, versioned by date; the applied rate is copied onto each order line.
CREATE TABLE tax_rates (
    id                    bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tax_class             text          NOT NULL CHECK (tax_class IN ('exempt','sst')),
    rate_percent          numeric(5,2)  NOT NULL CHECK (rate_percent BETWEEN 0 AND 100),
    valid_during          daterange     NOT NULL,
    created_at            timestamptz   NOT NULL DEFAULT now(),
    updated_at            timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT excl_tax_rates_overlap EXCLUDE USING gist (tax_class WITH =, valid_during WITH &&)
);

-- Priced quotes that became orders (kept for disputes). Quotes themselves are signed tokens.
CREATE TABLE quote_snapshots (
    id                    bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    quote_id              uuid          NOT NULL UNIQUE,
    order_id              bigint        NOT NULL UNIQUE,              -- → dm_order.orders.id
    customer_id           bigint,
    quote_body            jsonb         NOT NULL,
    created_at            timestamptz   NOT NULL DEFAULT now()
);
COMMENT ON TABLE quote_snapshots IS 'APPEND-ONLY: priced quotes that became orders';

-- ---------------------------------------------------------------------
-- Views
-- ---------------------------------------------------------------------
-- GET /promotions for a customer: usage left per live code.
CREATE VIEW coupon_usage AS
SELECT c.id AS coupon_id, c.code, r.customer_id, count(r.id) AS times_used,
       c.max_uses_per_customer - count(r.id) AS uses_left
  FROM coupons c
  JOIN coupon_redemptions r ON r.coupon_id = c.id AND r.status <> 'released'
 GROUP BY c.id, c.code, r.customer_id, c.max_uses_per_customer;

-- GET /catalog/promotions: live promotions with their product targets.
CREATE VIEW active_promotions AS
SELECT p.id, p.slug, p.name, p.badge, p.promotion_type, p.percent_off, p.amount_off, p.min_spend,
       p.buy_quantity, p.get_quantity, p.category_id, p.priority, p.starts_at, p.ends_at,
       COALESCE(array_agg(pp.product_id ORDER BY pp.product_id) FILTER (WHERE pp.product_id IS NOT NULL), '{}') AS product_ids
  FROM promotions p
  LEFT JOIN promotion_products pp ON pp.promotion_id = p.id
 WHERE p.is_active AND now() >= p.starts_at AND now() < p.ends_at
 GROUP BY p.id;

SELECT attach_updated_at_triggers();
