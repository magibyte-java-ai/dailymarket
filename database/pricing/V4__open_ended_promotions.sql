-- =====================================================================
-- dm_pricing V4: open-ended automatic promotions (frontend/prototype contract)
--
-- The admin form (PUT /admin/promotions/:id) may leave the start and/or end date blank: a blank start means
-- "live from now", a blank end means "never ends". starts_at / ends_at become nullable and the live view
-- treats NULL as open. chk_promotions_window still holds when both are set (a NULL operand passes a CHECK).
--
-- Baseline: database/setup.ps1 applies V2 + V3 directly and the services use spring.flyway.baseline-version=3,
-- so Flyway applies this file on the next service start. Databases built by an updated setup.ps1 that already
-- include V4 must set baseline-version 4 instead.
-- =====================================================================

-- The view depends on the columns' nullability only through its WHERE clause, but recreate it after the change.
DROP VIEW IF EXISTS active_promotions;

ALTER TABLE promotions ALTER COLUMN starts_at DROP NOT NULL;
ALTER TABLE promotions ALTER COLUMN ends_at   DROP NOT NULL;

-- GET /promotions/automatic and quotes: live promotions with their product targets (NULL dates = open-ended).
CREATE VIEW active_promotions AS
SELECT p.id, p.slug, p.name, p.badge, p.promotion_type, p.percent_off, p.amount_off, p.min_spend,
       p.buy_quantity, p.get_quantity, p.category_id, p.priority, p.starts_at, p.ends_at,
       COALESCE(array_agg(pp.product_id ORDER BY pp.product_id) FILTER (WHERE pp.product_id IS NOT NULL), '{}') AS product_ids
  FROM promotions p
  LEFT JOIN promotion_products pp ON pp.promotion_id = p.id
 WHERE p.is_active
   AND (p.starts_at IS NULL OR now() >= p.starts_at)
   AND (p.ends_at   IS NULL OR now() <  p.ends_at)
 GROUP BY p.id;
