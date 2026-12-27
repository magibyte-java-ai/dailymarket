-- order-service: the cart an order was placed from (guest carts are "g-<uuid>", customers "c-<id>").
-- Lets delivery-service / care-service recognise the guest who placed an order (GET /internal/orders/{n} cartId)
-- without asking for the contact details again. Nullable: orders placed before this migration have none.
ALTER TABLE orders ADD COLUMN IF NOT EXISTS cart_id text CHECK (cart_id IS NULL OR length(cart_id) <= 100);
CREATE INDEX IF NOT EXISTS idx_orders_cart_id ON orders (cart_id) WHERE cart_id IS NOT NULL;