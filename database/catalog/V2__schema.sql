-- =====================================================================
-- dm_catalog · catalog-service
-- APIs: GET /categories, /products, /products/:id (shopper reads are
--       served from OpenSearch + Redis; this is the write model),
--       /admin/products (list/save/delete/import), POST /admin/media,
--       /admin/categories (+ subcategories), /admin/product-options
-- Hierarchy: categories › subcategories › products › product_variants,
--            with option_groups › option_choices priced per product.
-- English is stored on the base row; Chinese and Malay in *_translations.
-- =====================================================================

CREATE TABLE vendors (
    id                  bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                citext        NOT NULL UNIQUE,                     -- 'v-daily'
    name                text          NOT NULL,
    is_active           boolean       NOT NULL DEFAULT true,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now()
);

CREATE TABLE categories (
    id                  bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    slug                citext        NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9-]+$'),   -- API Category.id "fish"
    name                citext        NOT NULL UNIQUE,                     -- NAME_TAKEN (409)
    emoji               text,
    image_url           text,
    tax_class           text          NOT NULL DEFAULT 'exempt' CHECK (tax_class IN ('exempt','sst')),
    sort_order          integer       NOT NULL DEFAULT 0,
    is_active           boolean       NOT NULL DEFAULT true,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now()
);

CREATE TABLE category_translations (
    category_id         bigint        NOT NULL REFERENCES categories (id) ON DELETE CASCADE ON UPDATE CASCADE,
    language_code       text          NOT NULL CHECK (language_code IN ('zh','ms')),
    name                text          NOT NULL,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (category_id, language_code)
);

CREATE TABLE subcategories (
    id                  bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    category_id         bigint        NOT NULL REFERENCES categories (id) ON DELETE CASCADE ON UPDATE CASCADE,
    slug                citext        NOT NULL CHECK (slug ~ '^[a-z0-9-]+$'),
    name                text          NOT NULL,
    sort_order          integer       NOT NULL DEFAULT 0,
    is_active           boolean       NOT NULL DEFAULT true,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_subcategories_slug UNIQUE (category_id, slug),
    CONSTRAINT uq_subcategories_id_category UNIQUE (id, category_id)   -- target of products' composite FK
);

CREATE TABLE subcategory_translations (
    subcategory_id      bigint        NOT NULL REFERENCES subcategories (id) ON DELETE CASCADE ON UPDATE CASCADE,
    language_code       text          NOT NULL CHECK (language_code IN ('zh','ms')),
    name                text          NOT NULL,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (subcategory_id, language_code)
);

CREATE TABLE products (
    id                  bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    slug                citext        NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9-]+$'),   -- API Product.id; ID_TAKEN (409)
    category_id         bigint        NOT NULL,
    subcategory_id      bigint        NOT NULL,
    vendor_id           bigint        NOT NULL REFERENCES vendors (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    name                text          NOT NULL CHECK (length(name) BETWEEN 2 AND 160),
    description         text,
    nutrition_info      text,
    serving_suggestion  text,
    specs               jsonb         NOT NULL DEFAULT '{}'::jsonb CHECK (jsonb_typeof(specs) = 'object'),  -- {"Origin":"Local coast",…}
    is_weighed          boolean       NOT NULL DEFAULT false,              -- sold by weight; final price after packing
    weight_step_grams   integer       CHECK (weight_step_grams > 0),
    max_weight_options  smallint      CHECK (max_weight_options BETWEEN 1 AND 50),
    weight_hold_percent numeric(5,2)  NOT NULL DEFAULT 10.00 CHECK (weight_hold_percent BETWEEN 0 AND 50),
    compare_at_price    numeric(12,2) CHECK (compare_at_price > 0),        -- "was" price
    is_new              boolean       NOT NULL DEFAULT false,
    tax_class           text          CHECK (tax_class IN ('exempt','sst')),  -- NULL = use the category's
    status              text          NOT NULL DEFAULT 'active' CHECK (status IN ('draft','active','archived')),
    source              text          NOT NULL DEFAULT 'added' CHECK (source IN ('demo','edited','added','imported')),
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    -- a product's subcategory must belong to its category; RESTRICT gives NOT_EMPTY (409)
    CONSTRAINT fk_products_subcategory FOREIGN KEY (subcategory_id, category_id)
        REFERENCES subcategories (id, category_id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT fk_products_category FOREIGN KEY (category_id)
        REFERENCES categories (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT chk_products_weight_rules CHECK (NOT is_weighed OR weight_step_grams IS NOT NULL)
);
CREATE INDEX idx_products_category_id ON products (category_id, subcategory_id);
CREATE INDEX idx_products_subcategory_id ON products (subcategory_id);
CREATE INDEX idx_products_vendor_id ON products (vendor_id);
CREATE INDEX idx_products_admin_list ON products (status, source, updated_at DESC);
CREATE INDEX idx_products_name_trgm ON products USING gin (name gin_trgm_ops);            -- admin search
CREATE INDEX idx_products_new ON products (created_at DESC) WHERE is_new AND status = 'active';

CREATE TABLE product_translations (
    product_id          bigint        NOT NULL REFERENCES products (id) ON DELETE CASCADE ON UPDATE CASCADE,
    language_code       text          NOT NULL CHECK (language_code IN ('zh','ms')),
    name                text          NOT NULL,
    description         text,
    nutrition_info      text,
    serving_suggestion  text,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (product_id, language_code)
);
CREATE INDEX idx_product_translations_name_trgm ON product_translations USING gin (name gin_trgm_ops);  -- "name in any language"

CREATE TABLE tags (
    id                  bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name                citext        NOT NULL UNIQUE,                     -- "Wild Caught", "Halal"
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now()
);

CREATE TABLE product_tags (
    product_id          bigint        NOT NULL REFERENCES products (id) ON DELETE CASCADE ON UPDATE CASCADE,
    tag_id              bigint        NOT NULL REFERENCES tags (id) ON DELETE CASCADE ON UPDATE CASCADE,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (product_id, tag_id)
);
CREATE INDEX idx_product_tags_tag_id ON product_tags (tag_id);

-- Sellable sizes. Weighed products store every selectable step (500 g, 550 g…);
-- is_price_point marks the weights the admin priced, the rest are generated.
CREATE TABLE product_variants (
    id                  bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id          bigint        NOT NULL REFERENCES products (id) ON DELETE CASCADE ON UPDATE CASCADE,
    code                citext        NOT NULL CHECK (code ~ '^[a-z0-9-]+$'),   -- API Variant.id "500g"
    sku                 citext        NOT NULL UNIQUE,
    label               text          NOT NULL,                            -- "500 g", "Small (600 g)"
    grams               integer       CHECK (grams > 0),
    price               numeric(12,2) NOT NULL CHECK (price > 0),          -- "Price must be more than 0."
    is_price_point      boolean       NOT NULL DEFAULT true,
    barcode             text,
    sort_order          integer       NOT NULL DEFAULT 0,
    is_active           boolean       NOT NULL DEFAULT true,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_product_variants_code UNIQUE (product_id, code)
);
CREATE INDEX idx_product_variants_product_id ON product_variants (product_id, sort_order) INCLUDE (code, price, grams, is_active);

-- Option library (GET/PUT /admin/product-options): Cutting Type, Packaging, Sauces…
CREATE TABLE option_groups (
    id                  bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code                citext        NOT NULL UNIQUE,                     -- API OptionGroup.id
    name                text          NOT NULL,
    selection_type      text          NOT NULL CHECK (selection_type IN ('single','multi')),
    is_cut              boolean       NOT NULL DEFAULT false,              -- the group a cart line's "cut" comes from
    sort_order          integer       NOT NULL DEFAULT 0,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_option_groups_one_cut_group ON option_groups (is_cut) WHERE is_cut;

CREATE TABLE option_group_translations (
    option_group_id     bigint        NOT NULL REFERENCES option_groups (id) ON DELETE CASCADE ON UPDATE CASCADE,
    language_code       text          NOT NULL CHECK (language_code IN ('zh','ms')),
    name                text          NOT NULL,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (option_group_id, language_code)
);

CREATE TABLE option_choices (
    id                  bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    option_group_id     bigint        NOT NULL REFERENCES option_groups (id) ON DELETE CASCADE ON UPDATE CASCADE,
    code                citext        NOT NULL,
    name                text          NOT NULL,                            -- "Fillet"
    default_price       numeric(12,2) NOT NULL DEFAULT 0 CHECK (default_price >= 0),
    sort_order          integer       NOT NULL DEFAULT 0,
    is_active           boolean       NOT NULL DEFAULT true,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_option_choices_code UNIQUE (option_group_id, code),
    CONSTRAINT uq_option_choices_id_group UNIQUE (id, option_group_id)
);

CREATE TABLE option_choice_translations (
    option_choice_id    bigint        NOT NULL REFERENCES option_choices (id) ON DELETE CASCADE ON UPDATE CASCADE,
    language_code       text          NOT NULL CHECK (language_code IN ('zh','ms')),
    name                text          NOT NULL,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (option_choice_id, language_code)
);

CREATE TABLE product_option_groups (
    product_id          bigint        NOT NULL REFERENCES products (id) ON DELETE CASCADE ON UPDATE CASCADE,
    option_group_id     bigint        NOT NULL REFERENCES option_groups (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    sort_order          integer       NOT NULL DEFAULT 0,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (product_id, option_group_id)
);
CREATE INDEX idx_product_option_groups_group_id ON product_option_groups (option_group_id);

-- Which choices a product offers and at what price ("Half fillet +RM4.00").
-- RESTRICT on option_choices gives IN_USE (409) when removing a used choice.
CREATE TABLE product_option_choices (
    product_id          bigint        NOT NULL,
    option_group_id     bigint        NOT NULL,
    option_choice_id    bigint        NOT NULL,
    price               numeric(12,2) NOT NULL CHECK (price >= 0),
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    PRIMARY KEY (product_id, option_choice_id),
    CONSTRAINT fk_product_option_choices_group FOREIGN KEY (product_id, option_group_id)
        REFERENCES product_option_groups (product_id, option_group_id) ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT fk_product_option_choices_choice FOREIGN KEY (option_choice_id, option_group_id)
        REFERENCES option_choices (id, option_group_id) ON DELETE RESTRICT ON UPDATE CASCADE
);
CREATE INDEX idx_product_option_choices_choice ON product_option_choices (option_choice_id, option_group_id);
CREATE INDEX idx_product_option_choices_group ON product_option_choices (product_id, option_group_id);

-- POST /admin/media → uploaded images (S3 + CDN).
CREATE TABLE media_assets (
    id                  bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id           uuid          NOT NULL DEFAULT gen_random_uuid() UNIQUE,   -- API "med_…"
    purpose             text          NOT NULL CHECK (purpose IN ('product','banner','category')),
    storage_key         text          NOT NULL UNIQUE,                     -- products/wild-grouper.webp
    content_type        text          NOT NULL CHECK (content_type IN ('image/jpeg','image/png','image/webp')),
    width_px            integer       NOT NULL CHECK (width_px > 0),
    height_px           integer       NOT NULL CHECK (height_px > 0),
    size_bytes          integer       NOT NULL CHECK (size_bytes BETWEEN 1 AND 5242880),   -- max 5 MB
    uploaded_by_staff_id bigint,                                           -- → dm_identity.staff_members.id
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now()
);

CREATE TABLE product_images (
    id                  bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id          bigint        NOT NULL REFERENCES products (id) ON DELETE CASCADE ON UPDATE CASCADE,
    media_asset_id      bigint        NOT NULL REFERENCES media_assets (id) ON DELETE RESTRICT ON UPDATE CASCADE,
    position            smallint      NOT NULL CHECK (position BETWEEN 0 AND 7),     -- 0 = cover; max 8 photos
    cut_option_choice_id bigint       REFERENCES option_choices (id) ON DELETE SET NULL ON UPDATE CASCADE,  -- Product.cutImages
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    CONSTRAINT uq_product_images_position UNIQUE (product_id, position),
    CONSTRAINT uq_product_images_media UNIQUE (product_id, media_asset_id)
);
CREATE INDEX idx_product_images_media_asset_id ON product_images (media_asset_id);
CREATE INDEX idx_product_images_cut ON product_images (cut_option_choice_id) WHERE cut_option_choice_id IS NOT NULL;
CREATE UNIQUE INDEX uq_product_images_one_per_cut ON product_images (product_id, cut_option_choice_id) WHERE cut_option_choice_id IS NOT NULL;

-- POST /admin/products/import (CSV)
CREATE TABLE product_import_jobs (
    id                  bigint        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    staff_member_id     bigint        NOT NULL,                            -- → dm_identity.staff_members.id
    update_existing     boolean       NOT NULL DEFAULT false,
    status              text          NOT NULL DEFAULT 'queued' CHECK (status IN ('queued','running','completed','failed')),
    created_count       integer       NOT NULL DEFAULT 0 CHECK (created_count >= 0),
    updated_count       integer       NOT NULL DEFAULT 0 CHECK (updated_count >= 0),
    failures            jsonb         NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(failures) = 'array'),  -- [{line, errors}]
    finished_at         timestamptz,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now()
);
CREATE INDEX idx_product_import_jobs_created_at ON product_import_jobs (created_at DESC);

-- ---------------------------------------------------------------------
-- Views used by the UI
-- ---------------------------------------------------------------------
-- Product cards (listing, search results, admin product list): one row per product.
CREATE VIEW product_cards AS
SELECT p.id, p.slug, p.name, c.slug AS category_slug, s.slug AS subcategory_slug, v.code AS vendor_code,
       cover.storage_key AS cover_image_key,
       price.min_price AS price_from, p.compare_at_price, p.is_new, p.is_weighed, p.status, p.source,
       (price.min_price IS NOT NULL AND p.compare_at_price IS NOT NULL AND p.compare_at_price > price.min_price) AS is_on_sale,
       EXISTS (SELECT 1 FROM product_option_groups g WHERE g.product_id = p.id) AS has_options,
       p.updated_at
  FROM products p
  JOIN categories c ON c.id = p.category_id
  JOIN subcategories s ON s.id = p.subcategory_id
  JOIN vendors v ON v.id = p.vendor_id
  LEFT JOIN LATERAL (SELECT m.storage_key FROM product_images i JOIN media_assets m ON m.id = i.media_asset_id
                      WHERE i.product_id = p.id ORDER BY i.position LIMIT 1) cover ON true
  LEFT JOIN LATERAL (SELECT min(pv.price) AS min_price FROM product_variants pv
                      WHERE pv.product_id = p.id AND pv.is_active) price ON true;

-- Option choices with this product's price (product page, cart validation).
CREATE VIEW product_option_prices AS
SELECT poc.product_id, g.code AS group_code, g.name AS group_name, g.selection_type, g.is_cut,
       ch.code AS choice_code, ch.name AS choice_name, poc.price,
       pog.sort_order AS group_sort, ch.sort_order AS choice_sort
  FROM product_option_choices poc
  JOIN product_option_groups pog ON pog.product_id = poc.product_id AND pog.option_group_id = poc.option_group_id
  JOIN option_groups g ON g.id = poc.option_group_id
  JOIN option_choices ch ON ch.id = poc.option_choice_id
 WHERE ch.is_active;

SELECT attach_updated_at_triggers();
