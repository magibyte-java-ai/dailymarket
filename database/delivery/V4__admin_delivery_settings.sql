-- =====================================================================
-- dm_delivery · Admin › Delivery settings as the storefront prototype edits them
--   * Pickup stores can be added from Admin › Delivery before they are linked to an inventory store,
--     so inventory_store_id becomes optional (still unique when set).
--   * "Free delivery over RM0" is a valid setting (free for every order), so thresholds may be 0.
-- =====================================================================

ALTER TABLE pickup_stores ALTER COLUMN inventory_store_id DROP NOT NULL;

ALTER TABLE delivery_zones DROP CONSTRAINT IF EXISTS delivery_zones_free_delivery_threshold_check;
ALTER TABLE delivery_zones ADD CONSTRAINT delivery_zones_free_delivery_threshold_check CHECK (free_delivery_threshold >= 0);

ALTER TABLE delivery_methods DROP CONSTRAINT IF EXISTS delivery_methods_free_delivery_threshold_check;
ALTER TABLE delivery_methods ADD CONSTRAINT delivery_methods_free_delivery_threshold_check CHECK (free_delivery_threshold >= 0);
