-- =====================================================================
-- dm_review · review-service: "Verified purchase" eligibility.
-- GET /products/:id/reviews returns verifiedBuyer = "this customer received the product in a delivered order",
-- and a review written after delivery is verified at once. V2 only had reviews.order_id, which ORDER_DELIVERED
-- could set only on reviews that already existed. This table remembers delivered (customer, product) pairs.
-- Filled by the ORDER_DELIVERED consumer (inbox-guarded, idempotent: first delivery wins).
-- =====================================================================

CREATE TABLE IF NOT EXISTS review_purchases (
    customer_id         bigint       NOT NULL,                     -- → dm_customer.customer_profiles.id
    product_id          bigint       NOT NULL,                     -- → dm_catalog.products.id
    order_id            bigint       NOT NULL,                     -- → dm_order.orders.id (first delivered order)
    delivered_at        timestamptz  NOT NULL DEFAULT now(),
    created_at          timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (customer_id, product_id)
);
CREATE INDEX IF NOT EXISTS idx_review_purchases_product_id ON review_purchases (product_id);
