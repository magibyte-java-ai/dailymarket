-- =====================================================================
-- dm_content · content-service · align with the React admin (prototype)
--  * banner backgrounds: the admin offers teal, orange, amber, navy, light
--    (the older sky/rose/emerald/slate stay valid for existing rows)
--  * page versions remember who published them by name (Admin › Content
--    shows "saved by <name>"; staff live in dm_identity, so a copy is kept)
-- =====================================================================

ALTER TABLE banners DROP CONSTRAINT IF EXISTS banners_theme_check;
ALTER TABLE banners DROP CONSTRAINT IF EXISTS chk_banners_theme;   -- re-runnable (setup.ps1 may have applied this already)
ALTER TABLE banners ADD CONSTRAINT chk_banners_theme
    CHECK (theme IN ('teal','orange','amber','navy','light','sky','rose','emerald','slate'));

ALTER TABLE page_versions ADD COLUMN IF NOT EXISTS published_by_name text;
