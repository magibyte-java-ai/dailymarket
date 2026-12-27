-- =====================================================================
-- dm_catalog · catalog-service · align with the React storefront/admin
-- (frontend/src/mocks/handlers/catalog.ts and admin-catalog.ts)
--  * products.emoji / products.tint: card placeholder emoji and tile tint
--    (prototype Product.emoji / tint; the editor sets the emoji)
--  * products.storage_info: Product.info.storage ("Keep chilled 0–4 °C")
--  * product_variants.compare_at_price: per-size was-price (admin variants)
--  * categories.tint: category tile background (Category.tint)
-- Weight price points need no column: product_variants.is_price_point
-- already marks the weights the admin priced (AdminProduct.weightPoints).
-- Product source keeps 'imported'; the API shows it as "added".
-- =====================================================================

ALTER TABLE products ADD COLUMN IF NOT EXISTS emoji text CHECK (emoji IS NULL OR length(emoji) <= 16);
ALTER TABLE products ADD COLUMN IF NOT EXISTS tint text CHECK (tint IS NULL OR length(tint) <= 80);
ALTER TABLE products ADD COLUMN IF NOT EXISTS storage_info text;

ALTER TABLE product_translations ADD COLUMN IF NOT EXISTS storage_info text;

ALTER TABLE product_variants ADD COLUMN IF NOT EXISTS compare_at_price numeric(12,2)
    CONSTRAINT chk_product_variants_compare_at CHECK (compare_at_price IS NULL OR compare_at_price > 0);

ALTER TABLE categories ADD COLUMN IF NOT EXISTS tint text CHECK (tint IS NULL OR length(tint) <= 80);

-- placeholders for existing rows: the category's emoji, as the prototype does for new products
UPDATE products p SET emoji = c.emoji FROM categories c WHERE c.id = p.category_id AND p.emoji IS NULL;
