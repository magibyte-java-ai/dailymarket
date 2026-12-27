# DailyMarket DM 2.0: schema and entity-relationship summary

This document explains how the PostgreSQL schema is organised, how the tables relate, and which API endpoints (`prototype/js/api.js`, 139 endpoints) each table serves.

* **Diagrams:** [ERD.md](ERD.md), generated from the live databases.
* **DDL:** `<service>/V2__schema.sql`.
* **Reference data:** `<service>/V3__reference_data.sql`.
* **Sample rows:** `seed/sample/<service>.sql`.

## Design at a glance

| Standard | How it's applied |
|---|---|
| Database per microservice | 14 databases (`dm_identity` … `dm_audit`). A service only reads and writes its own. |
| 3NF | No repeating groups. Arrays such as tags, handling options, alert channels and promotion products became join tables. Translations moved to `*_translations` tables. Derived values (balances, rating summaries, helpful counts, claim status, order item counts) are computed by views. |
| Naming | Lower-case `snake_case`, plural table names, `fk_`/`uq_`/`chk_`/`idx_`/`excl_` constraint and index prefixes |
| Keys | `id bigint GENERATED ALWAYS AS IDENTITY`. Rows the API exposes without a natural key also get `public_id uuid DEFAULT gen_random_uuid()`, so sequential ids never appear in URLs. Natural keys (slug, code, order_number, sku) are `UNIQUE`. |
| Types | `timestamptz`, `numeric(12,2)` money in MYR, `numeric(5,2)` percentages, `citext` for e-mails/codes/labels, `jsonb` only for free-form data (product specs, import failures, gateway payloads, audit snapshots), `int4range`/`daterange` with exclusion constraints, built-in `point`/`polygon` |
| Audit columns | `created_at` and `updated_at timestamptz NOT NULL DEFAULT now()` on every mutable table, with `updated_at` kept current by trigger. Append-only tables (ledgers, histories) have `created_at` only. |
| Integrity | Every foreign key states `ON DELETE` and `ON UPDATE`: CASCADE for owned children, RESTRICT for referenced master data, SET NULL for optional links. CHECK constraints and triggers enforce the business rules behind the API's 409/422 errors. |
| Performance | An index on every FK column; composite indexes in query order; partial indexes for hot subsets; GIN trigram indexes for search; BRIN on time series; monthly partitions for high-volume logs; `fillfactor 80` on counter tables |
| Security | Owner role for migrations and a DML-only app role per service. Tables marked `APPEND-ONLY` don't allow UPDATE or DELETE. Tax ids, card tokens and MFA secrets are stored encrypted (`bytea`). |

### Deliberate exceptions to 3NF (and why)

1. **Order lines copy product name, size, options and prices** (`order_items`, `order_item_options`). These are historical facts, what the customer bought at that price, so a later catalogue edit must not change them.
2. **Stock and slot counters** (`stock_levels.on_hand_quantity`/`reserved_quantity`, `slot_capacities.booked_count`). Computing them from movements on every add-to-cart would need many rows locked under flash-sale load. A single-row atomic `UPDATE … WHERE available >= qty` is the standard fix, and `stock_movements`/`slot_bookings` remain the audit trail.
3. **Cross-service snapshots** such as `claims.order_number`, `shipments.order_number` and `*.staff_name`. A service can't join another service's database, so it keeps the few display values it needs.

## Relationships by database

Within a database, relationships are real foreign keys. Arrows to another database (`→ dm_x`) are logical references: plain `bigint` columns kept in step by Kafka events.

### dm_identity: logins, staff and permissions
* `users` 1—N `user_social_logins`, `password_reset_tokens`, `refresh_tokens`
* `roles` N—M `permissions` through `role_permissions`
* `roles` 1—N `staff_members` (RESTRICT, so a role in use can't be deleted: IN_USE)
* `staff_members` 1—N `refresh_tokens`. Each token belongs to exactly one user or one staff member.
* **View `staff_permissions`:** the effective permissions per staff member, used to build the staff JWT.
* **APIs:** `/auth/*` (login, social, OTP, logout, password reset), `/admin/staff`, `/admin/roles`

### dm_customer: the shopper's profile
* `customer_profiles` (id = `dm_identity.users.id`) 1—N `customer_addresses`, `wishlist_items`, `consents`, `notification_preferences`, `payment_cards`, `data_export_requests`, `customer_notes`
* `customer_profiles` 1—1 `einvoice_profiles`, and 1—0..1 `cookie_consents` (anonymous devices also have cookie consents)
* `wishlist_items.product_id` → `dm_catalog.products`
* **View `customer_consent_states`:** the latest PDPA and marketing choice per customer
* **APIs:** `GET/PATCH/DELETE /me`, `/me/addresses`, `PUT /me/location`, `/wishlist`, `/me/consents`, `/me/cookie-consent`, `/me/notification-preferences`, `/me/einvoice-profile`, `/me/cards`, `/me/export`, `/admin/customers` (get, block, notes)

### dm_catalog: what we sell
* `categories` 1—N `subcategories` 1—N `products`. A composite FK guarantees a product's subcategory belongs to its category.
* `vendors` 1—N `products`
* `products` 1—N `product_variants` (sizes; weighed products list every 50 g step and flag the priced points), `product_images`, `product_translations`
* `products` N—M `tags` through `product_tags`
* `option_groups` 1—N `option_choices`. Products pick groups (`product_option_groups`) and price each choice (`product_option_choices`). The choice FK is RESTRICT, so a choice in use can't be removed: IN_USE.
* `media_assets` 1—N `product_images` (cut photos link to an `option_choices` row)
* **Translations:** `category_translations`, `subcategory_translations`, `option_group_translations`, `option_choice_translations`, all keyed by (row, `zh`/`ms`)
* **Views:** `product_cards` (listing card in one row) and `product_option_prices` (product page option list)
* **APIs:** `GET /categories`, `/products`, `/products/:id`, `/admin/products` (list, save, delete, import), `POST /admin/media`, `/admin/categories` (+ subcategories), `/admin/product-options`

### dm_content: banners, FAQ, policy pages
* `banners` 1—N `banner_translations`; `faq_items` 1—N `faq_item_translations`
* `pages` 1—N `page_versions`. Every published version is kept; one current version per page and language.
* **View `current_pages`:** what `GET /pages/:slug` returns
* **APIs:** `GET /banners`, `/faq`, `/pages/:slug`, `/admin/banners` (+ reorder), `/admin/faq`, `/admin/pages/:slug`

### dm_pricing: promo codes, promotions, tax
* `coupons` 1—N `coupon_redemptions` (→ `dm_order.orders`). A trigger enforces per-customer and total usage limits: PROMO_USED_UP.
* `coupons` 1—N `coupon_translations`
* `promotions` 1—N `promotion_products` (→ `dm_catalog.products`) and `promotion_translations`. `promotions.category_id` → `dm_catalog.categories`.
* `tax_rates`: an SST rate per period; an exclusion constraint prevents overlapping periods.
* `quote_snapshots`: priced quotes that became orders
* **Views:** `coupon_usage` (uses left per customer) and `active_promotions` (live promotions with their products)
* **APIs:** `GET /promotions`, `POST/DELETE /cart/promo`, `GET /catalog/promotions`, `/admin/coupons`, `/admin/promotions`

### dm_inventory: stock
* `stores` 1—N `stock_levels` (one row per pack size in units, or one pool per weighed product in grams)
* `stock_levels` 1—N `stock_buckets` (flash-sale split), `stock_reservations` (one per order line), `stock_movements` (monthly partitions, append-only)
* `stock_alerts` 1—N `stock_alert_channels`
* `stock_levels.product_id`/`variant_id` → `dm_catalog`; `stock_reservations.order_id`/`order_item_id` → `dm_order`
* **View `stock_availability`:** available quantity, low-stock flag and customers waiting
* **APIs:** `GET/PUT /admin/inventory`, `POST/DELETE /products/:id/notify`, stock checks in cart and checkout

### dm_order: orders
* `orders` 1—N `order_items` 1—N `order_item_options` (the cut and add-ons as bought)
* `orders` 1—1 `order_fulfillments` 1—N `order_fulfillment_handling`
* `orders` 1—N `order_status_history` (monthly partitions, append-only), `order_adjustments`, `order_discounts`, `order_notes`, `order_documents`
* `orders` 1—1 `einvoice_requests` and `checkout_sagas`
* Links out:
  * `order_items.product_id`/`variant_id` → `dm_catalog`
  * `orders.customer_id` → `dm_customer`
  * `order_fulfillments.shipment_id` → `dm_delivery`
* **Views:** `order_summaries` (My Orders and the admin list, including the derived customer status `processing/unpaid/shipping/delivered/canceled`) and `order_item_details` (lines with cut and add-ons flattened)
* **APIs:** `POST /orders`, `POST /checkout/validate`, `GET /me/orders`, `GET /orders/:id`, `/orders/:id/track|cancel|reorder|receipt`, `/admin/orders` (list, get, status, adjust, notes, e-invoice, driver, packing slip)

### dm_payment: money in and out
* `payment_providers` 1—N `payment_intents` (one intent per order)
* `payment_intents` 1—N:
  * `payment_transactions`: the append-only ledger. A trigger blocks over-capture and over-refund (OVER_REFUND).
  * `refunds`: one per claim, adjustment or cancellation
  * `gateway_messages`: monthly partitions
* `payment_settings`: the cash-on-delivery limit
* **View `payment_balances`:** authorised, collected, refunded and refundable amounts per payment
* **APIs:** `POST /payments/ipay88`, `PUT /payments/:id`, `GET /payment-methods`, `POST /admin/orders/:id/refund`

### dm_loyalty: wallet, points and referrals
* `wallet_accounts` 1—N `wallet_transactions`, and `points_accounts` 1—N `points_transactions`. Both are append-only ledgers, and triggers refuse any entry that would take a balance below zero (INSUFFICIENT_BALANCE, POINTS_TOO_FEW).
* `referral_codes` 1—N `referrals` (one per referred customer, never your own code: OWN_CODE) and `referral_invites`
* `loyalty_settings`: earn and redeem rules
* **Views:** `wallet_balances` and `points_balances`
* **APIs:** `GET /me/wallet`, `/me/points`, `/me/referral`, `POST /me/referral/invites|redeem`, `POST /checkout/rewards`, `POST /admin/customers/:id/wallet`

### dm_delivery: where, when and who delivers
* `delivery_zones` 1—N `zone_postcode_ranges` (no postcode in two zones) and `delivery_zone_days`
* `delivery_zones` N—M `delivery_methods` through `zone_method_fees`
* `delivery_methods` 1—N `time_slots` 1—N `slot_capacities` (per zone and day) 1—N `slot_bookings`
* `pickup_stores` (→ `dm_inventory.stores`), `drivers` and `delivery_methods` 1—N `shipments` 1—N `tracking_events` (monthly partitions)
* `delivery_settings`, `blackout_dates`, `handling_options` and `locations` are configuration and search data
* **View `zone_delivery_options`:** the methods and fees for a postcode (`WHERE postcode_range @> 50480`)
* **APIs:** `GET /locations`, `/delivery/quote|calendar|slots`, `/pickup-stores`, `/admin/delivery-settings`, driver assignment, tracking

### dm_review: ratings and reviews
* `reviews` (one per product per customer) 1—1 `review_replies`; 1—N `review_photos`, `review_comments`, `review_votes`. A trigger blocks voting on your own review.
* `reviews.product_id` → `dm_catalog`; `reviews.order_id` → `dm_order` (set means "verified buyer")
* **Views:** `product_review_summaries` (count, average, 5→1 breakdown, with photos) and `review_cards` (helpful and comment counts, reply, needs-reply flag)
* **APIs:** `GET/POST /products/:id/reviews`, `PUT /reviews/:id`, `POST /reviews/photos`, `POST /reviews/:id/helpful|comments`, `/admin/reviews`

### dm_care: problem reports and contact
* `claims` 1—N `claim_items`, `claim_photos`; `claims` 1—0..1 `claim_resolutions` (no resolution means the claim is open). A CHECK enforces the 3-day window.
* `contact_tickets`; `ticket_counters` gives race-free daily ticket numbers.
* **View `claim_overviews`:** status, claimed amount and counts
* **APIs:** `POST /orders/:id/claims`, `POST /claims/photos`, `GET /me/claims`, `/admin/claims` (+ resolve), `POST /contact`

### dm_notification: bell and messages
* `notification_templates` 1—N `notification_template_contents` (per channel and language)
* `notification_templates` 1—N `notifications` 1—N `notification_deliveries` (one per channel attempt, monthly partitions)
* `customer_channel_preferences` (copied from `dm_customer` by events) and `device_tokens`
* **View `unread_notification_counts`:** the bell badge count
* **APIs:** `GET /me/notifications`, `POST /me/notifications/read`, `POST /internal/notifications`

### dm_audit: who did what
* `audit_events`: append-only, monthly partitions, fed from Kafka by every service
* **API:** `GET /admin/audit-log`

### Not stored in PostgreSQL, by design
* **Carts:** Redis.
* **OTP codes, sessions and live driver GPS:** Redis.
* **Product search and listing:** OpenSearch.
* **Reports:** ClickHouse.

See `docs/architecture/data-architecture.md`.

## Sample data scenario

`setup.ps1 -LoadSampleData` loads one story across all 14 databases, 3–5 rows per table (single-row settings tables have exactly one row):

| Order | Customer | What it shows |
|---|---|---|
| DM-888801 | John Daily | Delivered by card. Weighed grouper with fillet + vacuum pack: RM78.92 authorised, RM72.62 captured after weighing, the rest released. SAVE10. Two reviews, two problem reports (one approved to wallet, one rejected). |
| DM-888802 | Nur Aina | Delivered by FPX, scheduled slot, FRESH5 + flash sale. Prawns substituted, so two partial refunds plus a claim refund. Completes John's referral. |
| DM-888803 | Ravi Kumar | Cash on delivery, pickup at Ara Damansara, ready for collection with code K7Q2. SST 5 % on herbal chicken. |
| DM-888804 | John Daily | Special delivery with handling requests, paid with 500 points + RM10 wallet + Touch 'n Go, then canceled: e-wallet refunded, points and wallet restored. |

At the end of the story, John's wallet holds RM30.00 and his points balance is 1,314. Every total satisfies the database's own CHECK formulas.
