-- =====================================================================
-- dm_review · review-service
-- APIs: GET /products/:id/reviews, POST /products/:id/reviews,
--       PUT /reviews/:reviewId, POST /reviews/photos,
--       POST /reviews/:id/helpful, POST /reviews/:id/comments,
--       /admin/reviews (list, hide/publish, reply, delete, delete comment)
-- Rating summaries and helpful counts are computed by views, not stored.
-- =====================================================================

CREATE TABLE reviews (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id           uuid         NOT NULL DEFAULT gen_random_uuid() UNIQUE,   -- API Review.id
    product_id          bigint       NOT NULL,                     -- → dm_catalog.products.id
    customer_id         bigint       NOT NULL,                     -- → dm_customer.customer_profiles.id
    order_id            bigint,                                    -- → dm_order.orders.id; set ⇒ "Verified buyer"
    author_name         text         NOT NULL,                     -- display name when posted ("Priya S.")
    rating              smallint     NOT NULL CHECK (rating BETWEEN 1 AND 5),
    title               text         CHECK (length(title) <= 120),
    body                text         NOT NULL CHECK (length(body) BETWEEN 10 AND 4000),   -- "Write at least 10 characters."
    language_code       text         NOT NULL DEFAULT 'en' CHECK (language_code IN ('en','zh','ms')),
    status              text         NOT NULL DEFAULT 'published' CHECK (status IN ('published','hidden')),
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_reviews_one_per_customer UNIQUE (product_id, customer_id)   -- ALREADY_REVIEWED (409)
);
-- Product page: newest / by stars (keyset paging on created_at, id)
CREATE INDEX idx_reviews_product_recent ON reviews (product_id, created_at DESC, id DESC) WHERE status = 'published';
CREATE INDEX idx_reviews_product_rating ON reviews (product_id, rating, created_at DESC) WHERE status = 'published';
CREATE INDEX idx_reviews_customer_id ON reviews (customer_id, created_at DESC);
CREATE INDEX idx_reviews_order_id ON reviews (order_id) WHERE order_id IS NOT NULL;
-- Admin: low ratings, hidden, free-text search
CREATE INDEX idx_reviews_low_rating ON reviews (created_at DESC) WHERE rating <= 3;
CREATE INDEX idx_reviews_hidden ON reviews (created_at DESC) WHERE status = 'hidden';
CREATE INDEX idx_reviews_text_trgm ON reviews USING gin ((coalesce(title, '') || ' ' || body) gin_trgm_ops);

-- The store's public reply (one per review).
CREATE TABLE review_replies (
    review_id           bigint       PRIMARY KEY REFERENCES reviews (id) ON DELETE CASCADE ON UPDATE CASCADE,
    body                text         NOT NULL CHECK (length(body) BETWEEN 1 AND 2000),
    author_name         text         NOT NULL DEFAULT 'DailyMarket',
    staff_member_id     bigint,                                    -- → dm_identity.staff_members.id
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE review_photos (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    review_id           bigint       NOT NULL REFERENCES reviews (id) ON DELETE CASCADE ON UPDATE CASCADE,
    position            smallint     NOT NULL CHECK (position BETWEEN 0 AND 5),
    image_url           text         NOT NULL,
    width_px            integer      CHECK (width_px > 0),
    height_px           integer      CHECK (height_px > 0),
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_review_photos_position UNIQUE (review_id, position)
);

CREATE TABLE review_comments (
    id                  bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    public_id           uuid         NOT NULL DEFAULT gen_random_uuid() UNIQUE,
    review_id           bigint       NOT NULL REFERENCES reviews (id) ON DELETE CASCADE ON UPDATE CASCADE,
    author_type         text         NOT NULL CHECK (author_type IN ('customer','staff')),   -- ReviewComment.staff
    author_id           bigint       NOT NULL,                     -- customer or staff id (other services)
    author_name         text         NOT NULL,
    body                text         NOT NULL CHECK (length(body) BETWEEN 1 AND 1000),
    status              text         NOT NULL DEFAULT 'published' CHECK (status IN ('published','hidden')),
    created_at          timestamptz  NOT NULL DEFAULT now(),
    updated_at          timestamptz  NOT NULL DEFAULT now()
);
CREATE INDEX idx_review_comments_review_id ON review_comments (review_id, created_at);

-- One helpful vote per shopper (ALREADY_VOTED 409). voter_key = 'c:<customer id>' or 'g:<guest cart id>'.
CREATE TABLE review_votes (
    review_id           bigint       NOT NULL REFERENCES reviews (id) ON DELETE CASCADE ON UPDATE CASCADE,
    voter_key           text         NOT NULL CHECK (voter_key ~ '^[cg]:.+$'),
    created_at          timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (review_id, voter_key)
);

-- You can't mark your own review helpful.
CREATE OR REPLACE FUNCTION forbid_own_review_vote() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
  IF EXISTS (SELECT 1 FROM reviews r WHERE r.id = NEW.review_id AND NEW.voter_key = 'c:' || r.customer_id) THEN
    RAISE EXCEPTION 'OWN_REVIEW: you can''t mark your own review helpful' USING ERRCODE = 'check_violation';
  END IF;
  RETURN NEW;
END $$;
CREATE TRIGGER trg_review_votes_not_own BEFORE INSERT ON review_votes
FOR EACH ROW EXECUTE FUNCTION forbid_own_review_vote();

-- ---------------------------------------------------------------------
-- Views
-- ---------------------------------------------------------------------
-- ReviewSummary { count, avg, dist, withPhotos } per product (published reviews only).
CREATE VIEW product_review_summaries AS
SELECT r.product_id,
       count(*)                                    AS review_count,
       round(avg(r.rating)::numeric, 2)            AS average_rating,
       count(*) FILTER (WHERE r.rating = 5)        AS five_star_count,
       count(*) FILTER (WHERE r.rating = 4)        AS four_star_count,
       count(*) FILTER (WHERE r.rating = 3)        AS three_star_count,
       count(*) FILTER (WHERE r.rating = 2)        AS two_star_count,
       count(*) FILTER (WHERE r.rating = 1)        AS one_star_count,
       count(*) FILTER (WHERE EXISTS (SELECT 1 FROM review_photos p WHERE p.review_id = r.id)) AS with_photos_count
  FROM reviews r
 WHERE r.status = 'published'
 GROUP BY r.product_id;

-- Review cards (product page and Admin › Reviews) with counts and the store reply.
CREATE VIEW review_cards AS
SELECT r.id, r.public_id, r.product_id, r.customer_id, r.author_name, r.rating, r.title, r.body, r.status,
       r.order_id IS NOT NULL                                                        AS is_verified_buyer,
       (SELECT count(*) FROM review_votes v WHERE v.review_id = r.id)                AS helpful_count,
       (SELECT count(*) FROM review_comments c WHERE c.review_id = r.id AND c.status = 'published') AS comment_count,
       ARRAY(SELECT p.image_url FROM review_photos p WHERE p.review_id = r.id ORDER BY p.position) AS photo_urls,
       rr.body AS reply_body, rr.author_name AS reply_author, rr.created_at AS replied_at,
       (r.rating <= 3 AND rr.review_id IS NULL)                                      AS needs_reply,
       r.created_at, r.updated_at
  FROM reviews r
  LEFT JOIN review_replies rr ON rr.review_id = r.id;

SELECT attach_updated_at_triggers();
