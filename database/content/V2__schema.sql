-- =====================================================================
-- dm_content · content-service
-- APIs: GET /banners, /faq, /pages/:slug; /admin/banners (list, save,
--       delete, reorder), PUT /admin/faq, PUT /admin/pages/:slug
-- =====================================================================

CREATE TABLE banners (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    slug                citext       NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9-]+$'),   -- API Banner.id "fresh-catch"
    title               text         NOT NULL,
    body_text           text,
    cta_label           text,                                         -- "Shop fish"
    link_url            text         NOT NULL,                        -- "#/shop?cat=fish"
    theme               text         NOT NULL DEFAULT 'teal' CHECK (theme IN ('teal','orange','sky','rose','amber','emerald','slate')),
    image_url           text,
    is_active           boolean      NOT NULL DEFAULT true,
    starts_at           timestamptz,
    ends_at             timestamptz,
    sort_order          integer      NOT NULL DEFAULT 0,               -- PUT /admin/banners/order rewrites this
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT chk_banners_dates CHECK (ends_at IS NULL OR starts_at IS NULL OR ends_at > starts_at)  -- "End date must be after the start date."
);
CREATE INDEX idx_banners_live ON banners (sort_order) WHERE is_active;

CREATE TABLE banner_translations (
    banner_id           bigint       NOT NULL REFERENCES banners (id) ON DELETE CASCADE ON UPDATE CASCADE,
    language_code       text         NOT NULL CHECK (language_code IN ('zh','ms')),
    title               text         NOT NULL,
    body_text           text,
    cta_label           text,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (banner_id, language_code)
);

CREATE TABLE faq_items (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    question            text         NOT NULL,
    answer              text         NOT NULL,
    sort_order          integer      NOT NULL DEFAULT 0,
    is_active           boolean      NOT NULL DEFAULT true,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_faq_items_sort ON faq_items (sort_order) WHERE is_active;

CREATE TABLE faq_item_translations (
    faq_item_id         bigint       NOT NULL REFERENCES faq_items (id) ON DELETE CASCADE ON UPDATE CASCADE,
    language_code       text         NOT NULL CHECK (language_code IN ('zh','ms')),
    question            text         NOT NULL,
    answer              text         NOT NULL,
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (faq_item_id, language_code)
);

-- Policy pages: privacy, terms, refunds, delivery.
CREATE TABLE pages (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    slug                citext       NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9-]+$'),
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now()
);

-- Every published version is kept: PDPA consents record which version a
-- customer accepted. Exactly one current version per page and language.
CREATE TABLE page_versions (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    page_id             bigint       NOT NULL REFERENCES pages (id) ON DELETE CASCADE ON UPDATE CASCADE,
    language_code       text         NOT NULL DEFAULT 'en' CHECK (language_code IN ('en','zh','ms')),
    version_number      integer      NOT NULL CHECK (version_number > 0),
    title               text         NOT NULL,
    body                text         NOT NULL,                        -- sanitised Markdown
    is_current          boolean      NOT NULL DEFAULT false,
    published_by_staff_id bigint,                                     -- → dm_identity.staff_members.id
    published_at        timestamptz  NOT NULL DEFAULT now(),
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_page_versions_number UNIQUE (page_id, language_code, version_number)
);
CREATE UNIQUE INDEX uq_page_versions_one_current ON page_versions (page_id, language_code) WHERE is_current;

-- View: what GET /pages/:slug returns.
CREATE VIEW current_pages AS
SELECT p.slug, v.language_code, v.title, v.body, v.version_number, v.published_at AS updated_at
  FROM pages p
  JOIN page_versions v ON v.page_id = p.id AND v.is_current;

SELECT attach_updated_at_triggers();
