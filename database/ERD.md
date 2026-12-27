# DailyMarket DM 2.0: entity-relationship diagrams

**Generated** by `database/tools/generate-erd.cjs` from the live databases' system catalogues. Do not edit by hand: change the migrations, rebuild, and re-run the generator.

* **Symbols:** `PK` primary key, `FK` foreign key, `UK` unique.
* **Lines:** `||--o{` one-to-many, `||--o|` one-to-one, and `|o--o{` is an optional parent (nullable FK).
* **Not shown:** every database also has the shared `outbox_events`, `inbox_events` and `idempotency_keys` tables (`common/V1__platform.sql`).
* **Money:** `numeric_12_2` is `numeric(12,2)`, in MYR.

## Databases and how they reference each other

Each microservice owns one database. Arrows are **logical references** (an id stored in one database that points at a row owned by another). PostgreSQL can't enforce foreign keys across databases, so the services keep these in step through Kafka events.

```mermaid
flowchart LR
  dm_identity["dm_identity<br/>8 tables · 1 view"]
  dm_customer["dm_customer<br/>10 tables · 1 view"]
  dm_catalog["dm_catalog<br/>19 tables · 2 views"]
  dm_content["dm_content<br/>6 tables · 1 view"]
  dm_pricing["dm_pricing<br/>8 tables · 2 views"]
  dm_inventory["dm_inventory<br/>8 tables · 1 view"]
  dm_order["dm_order<br/>12 tables · 2 views"]
  dm_payment["dm_payment<br/>6 tables · 1 view"]
  dm_loyalty["dm_loyalty<br/>8 tables · 2 views"]
  dm_delivery["dm_delivery<br/>16 tables · 1 view"]
  dm_review["dm_review<br/>5 tables · 2 views"]
  dm_care["dm_care<br/>6 tables · 1 view"]
  dm_notification["dm_notification<br/>6 tables · 1 view"]
  dm_audit["dm_audit<br/>1 table · 0 views"]
  dm_audit -. "staff_members" .-> dm_identity
  dm_care -. "customer_profiles" .-> dm_customer
  dm_care -. "staff_members" .-> dm_identity
  dm_care -. "order_items, orders" .-> dm_order
  dm_catalog -. "staff_members" .-> dm_identity
  dm_content -. "staff_members" .-> dm_identity
  dm_customer -. "products" .-> dm_catalog
  dm_customer -. "staff_members, users" .-> dm_identity
  dm_delivery -. "stores" .-> dm_inventory
  dm_delivery -. "orders" .-> dm_order
  dm_inventory -. "product_variants, products" .-> dm_catalog
  dm_inventory -. "customer_profiles" .-> dm_customer
  dm_inventory -. "staff_members" .-> dm_identity
  dm_inventory -. "order_items, orders" .-> dm_order
  dm_loyalty -. "customer_profiles" .-> dm_customer
  dm_loyalty -. "staff_members" .-> dm_identity
  dm_loyalty -. "orders" .-> dm_order
  dm_notification -. "customer_profiles" .-> dm_customer
  dm_order -. "product_variants, products" .-> dm_catalog
  dm_order -. "customer_profiles" .-> dm_customer
  dm_order -. "handling_options, shipments" .-> dm_delivery
  dm_order -. "staff_members" .-> dm_identity
  dm_payment -. "customer_profiles" .-> dm_customer
  dm_payment -. "staff_members" .-> dm_identity
  dm_payment -. "orders" .-> dm_order
  dm_pricing -. "categories, products" .-> dm_catalog
  dm_pricing -. "customer_profiles" .-> dm_customer
  dm_pricing -. "orders" .-> dm_order
  dm_review -. "products" .-> dm_catalog
  dm_review -. "customer_profiles" .-> dm_customer
  dm_review -. "staff_members" .-> dm_identity
  dm_review -. "orders" .-> dm_order
```

## dm_identity

8 tables, views: `staff_permissions`.

```mermaid
erDiagram
  password_reset_tokens {
    bigint id PK
    bigint user_id FK
    bytea token_hash UK
    timestamptz expires_at
    timestamptz used_at
    timestamptz created_at
    timestamptz updated_at
  }
  permissions {
    bigint id PK
    citext code UK
    text label
    smallint sort_order
    timestamptz created_at
    timestamptz updated_at
  }
  refresh_tokens {
    bigint id PK
    bigint user_id FK
    bigint staff_member_id FK
    uuid family_id
    bytea token_hash UK
    text user_agent
    timestamptz expires_at
    timestamptz revoked_at
    timestamptz created_at
    timestamptz updated_at
  }
  role_permissions {
    bigint role_id PK, FK
    bigint permission_id PK, FK
    timestamptz created_at
  }
  roles {
    bigint id PK
    citext code UK
    citext label UK
    boolean is_locked
    timestamptz created_at
    timestamptz updated_at
  }
  staff_members {
    bigint id PK
    uuid public_id UK
    text full_name
    citext email UK
    bigint role_id FK
    text password_hash
    bytea mfa_secret_encrypted
    boolean is_active
    bytea invite_token_hash UK
    timestamptz invited_at
    timestamptz last_login_at
    timestamptz created_at
    timestamptz updated_at
  }
  user_social_logins {
    bigint id PK
    bigint user_id FK
    text provider
    text provider_subject
    timestamptz created_at
    timestamptz updated_at
  }
  users {
    bigint id PK
    uuid public_id UK
    citext email UK
    text phone UK
    text password_hash
    text status
    timestamptz last_login_at
    timestamptz created_at
    timestamptz updated_at
  }
  users ||--o{ password_reset_tokens : "user_id"
  staff_members |o--o{ refresh_tokens : "staff_member_id"
  users |o--o{ refresh_tokens : "user_id"
  permissions ||--o{ role_permissions : "permission_id"
  roles ||--o{ role_permissions : "role_id"
  roles ||--o{ staff_members : "role_id"
  users ||--o{ user_social_logins : "user_id"
```

| Foreign key | References | On delete | On update |
|---|---|---|---|
| `password_reset_tokens(user_id)` | `users` | CASCADE | CASCADE |
| `refresh_tokens(staff_member_id)` | `staff_members` | CASCADE | CASCADE |
| `refresh_tokens(user_id)` | `users` | CASCADE | CASCADE |
| `role_permissions(permission_id)` | `permissions` | CASCADE | CASCADE |
| `role_permissions(role_id)` | `roles` | CASCADE | CASCADE |
| `staff_members(role_id)` | `roles` | RESTRICT | CASCADE |
| `user_social_logins(user_id)` | `users` | CASCADE | CASCADE |


## dm_customer

10 tables, views: `customer_consent_states`.

```mermaid
erDiagram
  consents {
    bigint id PK
    bigint customer_id FK
    text purpose
    boolean is_granted
    text policy_version
    text source
    timestamptz created_at
  }
  cookie_consents {
    bigint id PK
    bigint customer_id FK, UK
    uuid device_id UK
    boolean allows_analytics
    boolean allows_marketing
    text policy_version
    timestamptz created_at
    timestamptz updated_at
  }
  customer_addresses {
    bigint id PK
    uuid public_id UK
    bigint customer_id FK
    citext label
    text recipient_name
    text phone
    text address_line1
    text address_line2
    text city
    text state
    char5 postcode
    numeric_9_6 latitude
    numeric_9_6 longitude
    boolean is_default
    timestamptz created_at
    timestamptz updated_at
  }
  customer_notes {
    bigint id PK
    bigint customer_id FK
    text body
    bigint staff_member_id
    text staff_name
    timestamptz created_at
    timestamptz updated_at
  }
  customer_profiles {
    bigint id PK
    text full_name
    text display_name
    text preferred_language
    text location_name
    text location_area
    char5 location_postcode
    text substitution_preference
    boolean is_blocked
    text blocked_reason
    text deletion_reason
    timestamptz deleted_at
    timestamptz created_at
    timestamptz updated_at
  }
  data_export_requests {
    bigint id PK
    bigint customer_id FK
    text status
    text file_url
    timestamptz expires_at
    timestamptz completed_at
    timestamptz created_at
    timestamptz updated_at
  }
  einvoice_profiles {
    bigint customer_id PK, FK
    text buyer_name
    bytea tin_encrypted
    bytea id_number_encrypted
    citext email
    text billing_address
    timestamptz created_at
    timestamptz updated_at
  }
  notification_preferences {
    bigint customer_id PK, FK
    text topic PK
    text channel PK
    boolean is_enabled
    timestamptz created_at
    timestamptz updated_at
  }
  payment_cards {
    bigint id PK
    uuid public_id UK
    bigint customer_id FK
    bytea gateway_token_encrypted
    text brand
    char4 last4
    smallint expiry_month
    smallint expiry_year
    boolean is_default
    timestamptz created_at
    timestamptz updated_at
  }
  wishlist_items {
    bigint customer_id PK, FK
    bigint product_id PK
    timestamptz created_at
  }
  customer_profiles ||--o{ consents : "customer_id"
  customer_profiles |o--o| cookie_consents : "customer_id"
  customer_profiles ||--o{ customer_addresses : "customer_id"
  customer_profiles ||--o{ customer_notes : "customer_id"
  customer_profiles ||--o{ data_export_requests : "customer_id"
  customer_profiles ||--o| einvoice_profiles : "customer_id"
  customer_profiles ||--o{ notification_preferences : "customer_id"
  customer_profiles ||--o{ payment_cards : "customer_id"
  customer_profiles ||--o{ wishlist_items : "customer_id"
```

| Foreign key | References | On delete | On update |
|---|---|---|---|
| `consents(customer_id)` | `customer_profiles` | CASCADE | CASCADE |
| `cookie_consents(customer_id)` | `customer_profiles` | CASCADE | CASCADE |
| `customer_addresses(customer_id)` | `customer_profiles` | CASCADE | CASCADE |
| `customer_notes(customer_id)` | `customer_profiles` | CASCADE | CASCADE |
| `data_export_requests(customer_id)` | `customer_profiles` | CASCADE | CASCADE |
| `einvoice_profiles(customer_id)` | `customer_profiles` | CASCADE | CASCADE |
| `notification_preferences(customer_id)` | `customer_profiles` | CASCADE | CASCADE |
| `payment_cards(customer_id)` | `customer_profiles` | CASCADE | CASCADE |
| `wishlist_items(customer_id)` | `customer_profiles` | CASCADE | CASCADE |

References to other databases (logical, not enforced by PostgreSQL):

| Column | Points at |
|---|---|
| `customer_profiles.id` | `dm_identity.users.id` |
| `wishlist_items.product_id` | `dm_catalog.products.id` |
| `customer_notes.staff_member_id` | `dm_identity.staff_members.id` |

Append-only (the app role can't UPDATE or DELETE): `consents`.

## dm_catalog

19 tables, views: `product_cards`, `product_option_prices`.

```mermaid
erDiagram
  categories {
    bigint id PK
    citext slug UK
    citext name UK
    text emoji
    text image_url
    text tax_class
    integer sort_order
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  category_translations {
    bigint category_id PK, FK
    text language_code PK
    text name
    timestamptz created_at
    timestamptz updated_at
  }
  media_assets {
    bigint id PK
    uuid public_id UK
    text purpose
    text storage_key UK
    text content_type
    integer width_px
    integer height_px
    integer size_bytes
    bigint uploaded_by_staff_id
    timestamptz created_at
    timestamptz updated_at
  }
  option_choice_translations {
    bigint option_choice_id PK, FK
    text language_code PK
    text name
    timestamptz created_at
    timestamptz updated_at
  }
  option_choices {
    bigint id PK
    bigint option_group_id FK
    citext code
    text name
    numeric_12_2 default_price
    integer sort_order
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  option_group_translations {
    bigint option_group_id PK, FK
    text language_code PK
    text name
    timestamptz created_at
    timestamptz updated_at
  }
  option_groups {
    bigint id PK
    citext code UK
    text name
    text selection_type
    boolean is_cut
    integer sort_order
    timestamptz created_at
    timestamptz updated_at
  }
  product_images {
    bigint id PK
    bigint product_id FK
    bigint media_asset_id FK
    smallint position
    bigint cut_option_choice_id FK
    timestamptz created_at
    timestamptz updated_at
  }
  product_import_jobs {
    bigint id PK
    bigint staff_member_id
    boolean update_existing
    text status
    integer created_count
    integer updated_count
    jsonb failures
    timestamptz finished_at
    timestamptz created_at
    timestamptz updated_at
  }
  product_option_choices {
    bigint product_id PK, FK
    bigint option_group_id FK
    bigint option_choice_id PK, FK
    numeric_12_2 price
    timestamptz created_at
    timestamptz updated_at
  }
  product_option_groups {
    bigint product_id PK, FK
    bigint option_group_id PK, FK
    integer sort_order
    timestamptz created_at
    timestamptz updated_at
  }
  product_tags {
    bigint product_id PK, FK
    bigint tag_id PK, FK
    timestamptz created_at
  }
  product_translations {
    bigint product_id PK, FK
    text language_code PK
    text name
    text description
    text nutrition_info
    text serving_suggestion
    timestamptz created_at
    timestamptz updated_at
  }
  product_variants {
    bigint id PK
    bigint product_id FK
    citext code
    citext sku UK
    text label
    integer grams
    numeric_12_2 price
    boolean is_price_point
    text barcode
    integer sort_order
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  products {
    bigint id PK
    citext slug UK
    bigint category_id FK
    bigint subcategory_id FK
    bigint vendor_id FK
    text name
    text description
    text nutrition_info
    text serving_suggestion
    jsonb specs
    boolean is_weighed
    integer weight_step_grams
    smallint max_weight_options
    numeric_5_2 weight_hold_percent
    numeric_12_2 compare_at_price
    boolean is_new
    text tax_class
    text status
    text source
    timestamptz created_at
    timestamptz updated_at
  }
  subcategories {
    bigint id PK
    bigint category_id FK
    citext slug
    text name
    integer sort_order
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  subcategory_translations {
    bigint subcategory_id PK, FK
    text language_code PK
    text name
    timestamptz created_at
    timestamptz updated_at
  }
  tags {
    bigint id PK
    citext name UK
    timestamptz created_at
    timestamptz updated_at
  }
  vendors {
    bigint id PK
    citext code UK
    text name
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  categories ||--o{ category_translations : "category_id"
  option_choices ||--o{ option_choice_translations : "option_choice_id"
  option_groups ||--o{ option_choices : "option_group_id"
  option_groups ||--o{ option_group_translations : "option_group_id"
  option_choices |o--o{ product_images : "cut_option_choice_id"
  media_assets ||--o{ product_images : "media_asset_id"
  products ||--o{ product_images : "product_id"
  option_choices ||--o{ product_option_choices : "option_choice_id, option_group_id"
  product_option_groups ||--o{ product_option_choices : "product_id, option_group_id"
  option_groups ||--o{ product_option_groups : "option_group_id"
  products ||--o{ product_option_groups : "product_id"
  products ||--o{ product_tags : "product_id"
  tags ||--o{ product_tags : "tag_id"
  products ||--o{ product_translations : "product_id"
  products ||--o{ product_variants : "product_id"
  categories ||--o{ products : "category_id"
  subcategories ||--o{ products : "subcategory_id, category_id"
  vendors ||--o{ products : "vendor_id"
  categories ||--o{ subcategories : "category_id"
  subcategories ||--o{ subcategory_translations : "subcategory_id"
```

| Foreign key | References | On delete | On update |
|---|---|---|---|
| `category_translations(category_id)` | `categories` | CASCADE | CASCADE |
| `option_choice_translations(option_choice_id)` | `option_choices` | CASCADE | CASCADE |
| `option_choices(option_group_id)` | `option_groups` | CASCADE | CASCADE |
| `option_group_translations(option_group_id)` | `option_groups` | CASCADE | CASCADE |
| `product_images(cut_option_choice_id)` | `option_choices` | SET NULL | CASCADE |
| `product_images(media_asset_id)` | `media_assets` | RESTRICT | CASCADE |
| `product_images(product_id)` | `products` | CASCADE | CASCADE |
| `product_option_choices(option_choice_id, option_group_id)` | `option_choices` | RESTRICT | CASCADE |
| `product_option_choices(product_id, option_group_id)` | `product_option_groups` | CASCADE | CASCADE |
| `product_option_groups(option_group_id)` | `option_groups` | RESTRICT | CASCADE |
| `product_option_groups(product_id)` | `products` | CASCADE | CASCADE |
| `product_tags(product_id)` | `products` | CASCADE | CASCADE |
| `product_tags(tag_id)` | `tags` | CASCADE | CASCADE |
| `product_translations(product_id)` | `products` | CASCADE | CASCADE |
| `product_variants(product_id)` | `products` | CASCADE | CASCADE |
| `products(category_id)` | `categories` | RESTRICT | CASCADE |
| `products(subcategory_id, category_id)` | `subcategories` | RESTRICT | CASCADE |
| `products(vendor_id)` | `vendors` | RESTRICT | CASCADE |
| `subcategories(category_id)` | `categories` | CASCADE | CASCADE |
| `subcategory_translations(subcategory_id)` | `subcategories` | CASCADE | CASCADE |

References to other databases (logical, not enforced by PostgreSQL):

| Column | Points at |
|---|---|
| `media_assets.uploaded_by_staff_id` | `dm_identity.staff_members.id` |
| `product_import_jobs.staff_member_id` | `dm_identity.staff_members.id` |


## dm_content

6 tables, views: `current_pages`.

```mermaid
erDiagram
  banner_translations {
    bigint banner_id PK, FK
    text language_code PK
    text title
    text body_text
    text cta_label
    timestamptz created_at
    timestamptz updated_at
  }
  banners {
    bigint id PK
    citext slug UK
    text title
    text body_text
    text cta_label
    text link_url
    text theme
    text image_url
    boolean is_active
    timestamptz starts_at
    timestamptz ends_at
    integer sort_order
    timestamptz created_at
    timestamptz updated_at
  }
  faq_item_translations {
    bigint faq_item_id PK, FK
    text language_code PK
    text question
    text answer
    timestamptz created_at
    timestamptz updated_at
  }
  faq_items {
    bigint id PK
    text question
    text answer
    integer sort_order
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  page_versions {
    bigint id PK
    bigint page_id FK
    text language_code
    integer version_number
    text title
    text body
    boolean is_current
    bigint published_by_staff_id
    timestamptz published_at
    timestamptz created_at
    timestamptz updated_at
  }
  pages {
    bigint id PK
    citext slug UK
    timestamptz created_at
    timestamptz updated_at
  }
  banners ||--o{ banner_translations : "banner_id"
  faq_items ||--o{ faq_item_translations : "faq_item_id"
  pages ||--o{ page_versions : "page_id"
```

| Foreign key | References | On delete | On update |
|---|---|---|---|
| `banner_translations(banner_id)` | `banners` | CASCADE | CASCADE |
| `faq_item_translations(faq_item_id)` | `faq_items` | CASCADE | CASCADE |
| `page_versions(page_id)` | `pages` | CASCADE | CASCADE |

References to other databases (logical, not enforced by PostgreSQL):

| Column | Points at |
|---|---|
| `page_versions.published_by_staff_id` | `dm_identity.staff_members.id` |


## dm_pricing

8 tables, views: `active_promotions`, `coupon_usage`.

```mermaid
erDiagram
  coupon_redemptions {
    bigint id PK
    bigint coupon_id FK
    bigint order_id
    bigint customer_id
    numeric_12_2 discount_amount
    text status
    timestamptz created_at
    timestamptz updated_at
  }
  coupon_translations {
    bigint coupon_id PK, FK
    text language_code PK
    text title
    text label
    timestamptz created_at
    timestamptz updated_at
  }
  coupons {
    bigint id PK
    citext code UK
    text title
    text label
    text discount_type
    numeric_10_2 discount_value
    numeric_12_2 max_discount
    numeric_12_2 min_spend
    integer max_uses_per_customer
    integer max_uses_total
    boolean is_first_order_only
    date starts_on
    date expires_on
    boolean is_built_in
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  promotion_products {
    bigint promotion_id PK, FK
    bigint product_id PK
    timestamptz created_at
  }
  promotion_translations {
    bigint promotion_id PK, FK
    text language_code PK
    text name
    text badge
    timestamptz created_at
    timestamptz updated_at
  }
  promotions {
    bigint id PK
    citext slug UK
    text name
    text badge
    text promotion_type
    numeric_5_2 percent_off
    numeric_12_2 amount_off
    numeric_12_2 min_spend
    smallint buy_quantity
    smallint get_quantity
    bigint category_id
    integer priority
    timestamptz starts_at
    timestamptz ends_at
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  quote_snapshots {
    bigint id PK
    uuid quote_id UK
    bigint order_id UK
    bigint customer_id
    jsonb quote_body
    timestamptz created_at
  }
  tax_rates {
    bigint id PK
    text tax_class
    numeric_5_2 rate_percent
    daterange valid_during
    timestamptz created_at
    timestamptz updated_at
  }
  coupons ||--o{ coupon_redemptions : "coupon_id"
  coupons ||--o{ coupon_translations : "coupon_id"
  promotions ||--o{ promotion_products : "promotion_id"
  promotions ||--o{ promotion_translations : "promotion_id"
```

| Foreign key | References | On delete | On update |
|---|---|---|---|
| `coupon_redemptions(coupon_id)` | `coupons` | RESTRICT | CASCADE |
| `coupon_translations(coupon_id)` | `coupons` | CASCADE | CASCADE |
| `promotion_products(promotion_id)` | `promotions` | CASCADE | CASCADE |
| `promotion_translations(promotion_id)` | `promotions` | CASCADE | CASCADE |

References to other databases (logical, not enforced by PostgreSQL):

| Column | Points at |
|---|---|
| `coupon_redemptions.order_id` | `dm_order.orders.id` |
| `coupon_redemptions.customer_id` | `dm_customer.customer_profiles.id` |
| `promotions.category_id` | `dm_catalog.categories.id` |
| `promotion_products.product_id` | `dm_catalog.products.id` |
| `quote_snapshots.order_id` | `dm_order.orders.id` |

Append-only (the app role can't UPDATE or DELETE): `quote_snapshots`.

## dm_inventory

8 tables, views: `stock_availability`.

```mermaid
erDiagram
  inventory_settings {
    smallint id PK
    integer low_stock_threshold
    integer reservation_minutes
    timestamptz created_at
    timestamptz updated_at
  }
  stock_alert_channels {
    bigint stock_alert_id PK, FK
    text channel PK
    timestamptz created_at
  }
  stock_alerts {
    bigint id PK
    bigint customer_id
    bigint product_id
    timestamptz notified_at
    timestamptz created_at
    timestamptz updated_at
  }
  stock_buckets {
    bigint id PK
    bigint stock_level_id FK
    smallint bucket_number
    integer on_hand_quantity
    integer reserved_quantity
    timestamptz created_at
    timestamptz updated_at
  }
  stock_levels {
    bigint id PK
    bigint store_id FK
    bigint product_id
    bigint variant_id
    text unit
    integer on_hand_quantity
    integer reserved_quantity
    integer low_stock_threshold
    smallint bucket_count
    timestamptz created_at
    timestamptz updated_at
  }
  stock_movements {
    bigint id PK
    timestamptz created_at PK
    bigint stock_level_id FK
    integer quantity_change
    integer on_hand_after
    text reason
    text note
    text reference
    bigint staff_member_id
  }
  stock_reservations {
    bigint id PK
    bigint stock_level_id FK
    bigint order_id
    bigint order_item_id UK
    smallint bucket_number
    integer quantity
    text status
    timestamptz expires_at
    timestamptz created_at
    timestamptz updated_at
  }
  stores {
    bigint id PK
    citext code UK
    text name
    text store_type
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  stock_alerts ||--o{ stock_alert_channels : "stock_alert_id"
  stock_levels ||--o{ stock_buckets : "stock_level_id"
  stores ||--o{ stock_levels : "store_id"
  stock_levels ||--o{ stock_movements : "stock_level_id"
  stock_levels ||--o{ stock_reservations : "stock_level_id"
```

| Foreign key | References | On delete | On update |
|---|---|---|---|
| `stock_alert_channels(stock_alert_id)` | `stock_alerts` | CASCADE | CASCADE |
| `stock_buckets(stock_level_id)` | `stock_levels` | CASCADE | CASCADE |
| `stock_levels(store_id)` | `stores` | RESTRICT | CASCADE |
| `stock_movements(stock_level_id)` | `stock_levels` | RESTRICT | CASCADE |
| `stock_reservations(stock_level_id)` | `stock_levels` | RESTRICT | CASCADE |

References to other databases (logical, not enforced by PostgreSQL):

| Column | Points at |
|---|---|
| `stock_levels.product_id` | `dm_catalog.products.id` |
| `stock_levels.variant_id` | `dm_catalog.product_variants.id` |
| `stock_reservations.order_id` | `dm_order.orders.id` |
| `stock_reservations.order_item_id` | `dm_order.order_items.id` |
| `stock_movements.staff_member_id` | `dm_identity.staff_members.id` |
| `stock_alerts.customer_id` | `dm_customer.customer_profiles.id` |
| `stock_alerts.product_id` | `dm_catalog.products.id` |

Partitioned by month: `stock_movements`.  
Append-only (the app role can't UPDATE or DELETE): `stock_movements`.

## dm_order

12 tables, views: `order_item_details`, `order_summaries`.

```mermaid
erDiagram
  checkout_sagas {
    bigint id PK
    bigint order_id FK, UK
    text current_step
    text state
    timestamptz deadline_at
    text last_error
    timestamptz created_at
    timestamptz updated_at
  }
  einvoice_requests {
    bigint id PK
    bigint order_id FK, UK
    text buyer_name
    bytea tin_encrypted
    bytea id_number_encrypted
    citext buyer_email
    text billing_address
    text status
    text uin UK
    text qr_url
    smallint attempts
    text last_error
    timestamptz issued_at
    timestamptz created_at
    timestamptz updated_at
  }
  order_adjustments {
    bigint id PK
    bigint order_id FK
    bigint order_item_id FK
    numeric_12_2 amount
    numeric_12_2 charged_from_hold
    text settlement
    text note
    bigint staff_member_id
    text staff_name
    timestamptz created_at
  }
  order_discounts {
    bigint id PK
    bigint order_id FK
    text source
    citext reference_code
    text name
    numeric_12_2 amount
    timestamptz created_at
  }
  order_documents {
    bigint id PK
    bigint order_id FK
    text document_type
    text storage_key UK
    timestamptz created_at
    timestamptz updated_at
  }
  order_fulfillment_handling {
    bigint order_id PK, FK
    citext handling_code PK
    timestamptz created_at
  }
  order_fulfillments {
    bigint order_id PK, FK
    text fulfillment_type
    text delivery_method
    text zone_code
    date delivery_date
    text slot_label
    text recipient_name
    text recipient_phone
    text address_line1
    text address_line2
    text city
    text state
    char5 postcode
    text delivery_notes
    citext pickup_store_code
    bigint shipment_id
    timestamptz created_at
    timestamptz updated_at
  }
  order_item_options {
    bigint id PK
    bigint order_item_id FK
    citext option_group_code
    citext option_choice_code
    text option_name
    numeric_12_2 price
    timestamptz created_at
  }
  order_items {
    bigint id PK
    bigint order_id FK
    smallint line_number
    bigint product_id
    bigint variant_id
    citext product_slug
    citext sku
    text product_name
    text variant_label
    text image_url
    integer quantity
    numeric_12_2 unit_price
    numeric_12_2 unit_options_price
    numeric_12_2 discount_amount
    text tax_class
    numeric_5_2 tax_rate_percent
    numeric_12_2 tax_amount
    numeric_12_2 line_total
    boolean is_weighed
    integer estimated_grams
    integer actual_grams
    numeric_12_2 final_line_total
    text substitution_preference
    text outcome
    text substitute_name
    boolean is_reviewed
    timestamptz created_at
    timestamptz updated_at
  }
  order_notes {
    bigint id PK
    bigint order_id FK
    text body
    bigint staff_member_id
    text staff_name
    timestamptz created_at
    timestamptz updated_at
  }
  order_status_history {
    bigint id PK
    timestamptz created_at PK
    bigint order_id FK
    text from_status
    text to_status
    text actor_type
    bigint actor_id
    text actor_name
    text note
  }
  orders {
    bigint id PK
    citext order_number UK
    bigint customer_id
    text contact_name
    citext contact_email
    text contact_phone
    text language_code
    text status
    timestamptz status_changed_at
    text payment_method
    text payment_provider
    text payment_status
    timestamptz paid_at
    char3 currency
    numeric_12_2 subtotal_amount
    citext coupon_code
    numeric_12_2 coupon_discount
    numeric_12_2 promotion_discount
    numeric_12_2 shipping_fee
    numeric_12_2 shipping_discount
    numeric_12_2 sst_amount
    integer points_redeemed
    numeric_12_2 points_discount
    numeric_12_2 wallet_amount
    numeric_12_2 total_amount
    numeric_12_2 weight_hold_amount
    boolean is_hold_released
    numeric_12_2 final_amount
    integer points_to_earn
    text substitution_preference
    text customer_note
    boolean pdpa_consent
    boolean marketing_consent
    text cancel_reason
    uuid quote_id
    text idempotency_key UK
    timestamptz created_at
    timestamptz updated_at
  }
  orders ||--o| checkout_sagas : "order_id"
  orders ||--o| einvoice_requests : "order_id"
  orders ||--o{ order_adjustments : "order_id"
  order_items |o--o{ order_adjustments : "order_item_id"
  orders ||--o{ order_discounts : "order_id"
  orders ||--o{ order_documents : "order_id"
  order_fulfillments ||--o{ order_fulfillment_handling : "order_id"
  orders ||--o| order_fulfillments : "order_id"
  order_items ||--o{ order_item_options : "order_item_id"
  orders ||--o{ order_items : "order_id"
  orders ||--o{ order_notes : "order_id"
  orders ||--o{ order_status_history : "order_id"
```

| Foreign key | References | On delete | On update |
|---|---|---|---|
| `checkout_sagas(order_id)` | `orders` | CASCADE | CASCADE |
| `einvoice_requests(order_id)` | `orders` | CASCADE | CASCADE |
| `order_adjustments(order_id)` | `orders` | CASCADE | CASCADE |
| `order_adjustments(order_item_id)` | `order_items` | SET NULL | CASCADE |
| `order_discounts(order_id)` | `orders` | CASCADE | CASCADE |
| `order_documents(order_id)` | `orders` | CASCADE | CASCADE |
| `order_fulfillment_handling(order_id)` | `order_fulfillments` | CASCADE | CASCADE |
| `order_fulfillments(order_id)` | `orders` | CASCADE | CASCADE |
| `order_item_options(order_item_id)` | `order_items` | CASCADE | CASCADE |
| `order_items(order_id)` | `orders` | CASCADE | CASCADE |
| `order_notes(order_id)` | `orders` | CASCADE | CASCADE |
| `order_status_history(order_id)` | `orders` | CASCADE | CASCADE |

References to other databases (logical, not enforced by PostgreSQL):

| Column | Points at |
|---|---|
| `orders.customer_id` | `dm_customer.customer_profiles.id` |
| `order_items.product_id` | `dm_catalog.products.id` |
| `order_items.variant_id` | `dm_catalog.product_variants.id` |
| `order_fulfillments.shipment_id` | `dm_delivery.shipments.id` |
| `order_fulfillment_handling.handling_code` | `dm_delivery.handling_options.code` |
| `order_adjustments.staff_member_id` | `dm_identity.staff_members.id` |
| `order_notes.staff_member_id` | `dm_identity.staff_members.id` |

Partitioned by month: `order_status_history`.  
Append-only (the app role can't UPDATE or DELETE): `order_adjustments`, `order_discounts`, `order_item_options`, `order_status_history`.

## dm_payment

6 tables, views: `payment_balances`.

```mermaid
erDiagram
  gateway_messages {
    bigint id PK
    timestamptz created_at PK
    bigint payment_intent_id FK
    text direction
    text message_type
    jsonb body
    boolean is_signature_valid
  }
  payment_intents {
    bigint id PK
    bigint order_id UK
    citext order_number UK
    bigint customer_id
    text payment_method
    bigint payment_provider_id FK
    char3 currency
    numeric_12_2 amount
    numeric_12_2 weight_hold_amount
    text status
    text gateway_transaction_id UK
    timestamptz paid_at
    timestamptz expires_at
    timestamptz created_at
    timestamptz updated_at
  }
  payment_providers {
    bigint id PK
    text payment_method
    citext code UK
    text name
    text gateway_code
    boolean is_active
    integer sort_order
    timestamptz created_at
    timestamptz updated_at
  }
  payment_settings {
    smallint id PK
    boolean is_cod_enabled
    numeric_12_2 cod_max_amount
    integer intent_ttl_minutes
    timestamptz created_at
    timestamptz updated_at
  }
  payment_transactions {
    bigint id PK
    bigint payment_intent_id FK
    text transaction_type
    numeric_12_2 amount
    text reference_type
    text reference_id
    text gateway_reference
    timestamptz created_at
  }
  refunds {
    bigint id PK
    citext refund_number UK
    bigint payment_intent_id FK
    numeric_12_2 amount
    text destination
    text reason
    text reference_type
    text reference_id
    text status
    bigint requested_by_staff_id
    text gateway_reference
    timestamptz completed_at
    timestamptz created_at
    timestamptz updated_at
  }
  payment_intents ||--o{ gateway_messages : "payment_intent_id"
  payment_providers |o--o{ payment_intents : "payment_provider_id"
  payment_intents ||--o{ payment_transactions : "payment_intent_id"
  payment_intents ||--o{ refunds : "payment_intent_id"
```

| Foreign key | References | On delete | On update |
|---|---|---|---|
| `gateway_messages(payment_intent_id)` | `payment_intents` | RESTRICT | CASCADE |
| `payment_intents(payment_provider_id)` | `payment_providers` | RESTRICT | CASCADE |
| `payment_transactions(payment_intent_id)` | `payment_intents` | RESTRICT | CASCADE |
| `refunds(payment_intent_id)` | `payment_intents` | RESTRICT | CASCADE |

References to other databases (logical, not enforced by PostgreSQL):

| Column | Points at |
|---|---|
| `payment_intents.order_id` | `dm_order.orders.id` |
| `payment_intents.customer_id` | `dm_customer.customer_profiles.id` |
| `refunds.requested_by_staff_id` | `dm_identity.staff_members.id` |

Partitioned by month: `gateway_messages`.  
Append-only (the app role can't UPDATE or DELETE): `gateway_messages`, `payment_transactions`.

## dm_loyalty

8 tables, views: `points_balances`, `wallet_balances`.

```mermaid
erDiagram
  loyalty_settings {
    smallint id PK
    integer points_earned_per_ringgit
    integer points_per_ringgit_redeemed
    integer min_points_to_redeem
    numeric_5_2 max_redeem_percent
    numeric_12_2 referral_reward_amount
    numeric_12_2 referral_min_order_amount
    timestamptz created_at
    timestamptz updated_at
  }
  points_accounts {
    bigint customer_id PK
    text tier
    timestamptz created_at
    timestamptz updated_at
  }
  points_transactions {
    bigint id PK
    uuid public_id UK
    bigint customer_id FK
    text transaction_type
    text balance_bucket
    integer points
    text note
    text reference_type
    text reference_id
    date expires_on
    timestamptz created_at
  }
  referral_codes {
    bigint id PK
    bigint customer_id UK
    citext code UK
    timestamptz created_at
    timestamptz updated_at
  }
  referral_invites {
    bigint id PK
    uuid public_id UK
    bigint referral_code_id FK
    citext invitee_contact
    text invitee_name
    text status
    bigint referral_id FK
    timestamptz created_at
    timestamptz updated_at
  }
  referrals {
    bigint id PK
    bigint referral_code_id FK
    bigint referee_customer_id UK
    text status
    bigint qualifying_order_id
    numeric_12_2 reward_amount
    timestamptz completed_at
    timestamptz created_at
    timestamptz updated_at
  }
  wallet_accounts {
    bigint customer_id PK
    char3 currency
    boolean is_frozen
    timestamptz created_at
    timestamptz updated_at
  }
  wallet_transactions {
    bigint id PK
    uuid public_id UK
    bigint customer_id FK
    text transaction_type
    numeric_12_2 amount
    text note
    text reference_type
    text reference_id
    bigint staff_member_id
    timestamptz created_at
  }
  points_accounts ||--o{ points_transactions : "customer_id"
  referral_codes ||--o{ referral_invites : "referral_code_id"
  referrals |o--o{ referral_invites : "referral_id"
  referral_codes ||--o{ referrals : "referral_code_id"
  wallet_accounts ||--o{ wallet_transactions : "customer_id"
```

| Foreign key | References | On delete | On update |
|---|---|---|---|
| `points_transactions(customer_id)` | `points_accounts` | RESTRICT | CASCADE |
| `referral_invites(referral_code_id)` | `referral_codes` | CASCADE | CASCADE |
| `referral_invites(referral_id)` | `referrals` | SET NULL | CASCADE |
| `referrals(referral_code_id)` | `referral_codes` | RESTRICT | CASCADE |
| `wallet_transactions(customer_id)` | `wallet_accounts` | RESTRICT | CASCADE |

References to other databases (logical, not enforced by PostgreSQL):

| Column | Points at |
|---|---|
| `wallet_accounts.customer_id` | `dm_customer.customer_profiles.id` |
| `wallet_transactions.staff_member_id` | `dm_identity.staff_members.id` |
| `points_accounts.customer_id` | `dm_customer.customer_profiles.id` |
| `referral_codes.customer_id` | `dm_customer.customer_profiles.id` |
| `referrals.referee_customer_id` | `dm_customer.customer_profiles.id` |
| `referrals.qualifying_order_id` | `dm_order.orders.id` |

Append-only (the app role can't UPDATE or DELETE): `points_transactions`, `wallet_transactions`.

## dm_delivery

16 tables, views: `zone_delivery_options`.

```mermaid
erDiagram
  blackout_dates {
    bigint id PK
    date blackout_date UK
    text blackout_type
    text reason
    timestamptz created_at
    timestamptz updated_at
  }
  delivery_methods {
    bigint id PK
    citext code UK
    text method_group
    text name
    text description
    numeric_12_2 base_fee
    numeric_12_2 free_delivery_threshold
    boolean is_enabled
    integer sort_order
    timestamptz created_at
    timestamptz updated_at
  }
  delivery_settings {
    smallint id PK
    text timezone
    smallint booking_window_days
    smallint order_cutoff_hour
    smallint express_cutoff_hour
    smallint special_days_ahead
    timestamptz created_at
    timestamptz updated_at
  }
  delivery_zone_days {
    bigint zone_id PK, FK
    smallint weekday PK
    timestamptz created_at
  }
  delivery_zones {
    bigint id PK
    citext code UK
    text name
    text areas
    numeric_12_2 free_delivery_threshold
    smallint lead_days
    polygon boundary
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  drivers {
    bigint id PK
    uuid public_id UK
    text full_name
    text phone UK
    text vehicle
    text photo_url
    bigint home_zone_id FK
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  handling_options {
    bigint id PK
    citext code UK
    text name
    numeric_12_2 fee
    integer sort_order
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  locations {
    bigint id PK
    text name
    text area
    char5 postcode
    boolean is_popular
    timestamptz created_at
    timestamptz updated_at
  }
  pickup_stores {
    bigint id PK
    citext code UK
    bigint inventory_store_id UK
    text name
    text address
    text opening_hours
    point location
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  shipments {
    bigint id PK
    bigint order_id UK
    citext order_number UK
    citext tracking_number UK
    text carrier
    bigint delivery_method_id FK
    bigint pickup_store_id FK
    bigint driver_id FK
    text collection_code
    text status
    timestamptz eta_from
    timestamptz eta_to
    text proof_photo_url
    timestamptz delivered_at
    timestamptz created_at
    timestamptz updated_at
  }
  slot_bookings {
    bigint id PK
    bigint slot_capacity_id FK
    bigint order_id UK
    text status
    timestamptz expires_at
    timestamptz created_at
    timestamptz updated_at
  }
  slot_capacities {
    bigint id PK
    bigint zone_id FK
    bigint time_slot_id FK
    date delivery_date
    integer capacity
    integer booked_count
    timestamptz created_at
    timestamptz updated_at
  }
  time_slots {
    bigint id PK
    bigint delivery_method_id FK
    text label
    time starts_at
    time ends_at
    integer default_capacity
    integer sort_order
    boolean is_active
    timestamptz created_at
    timestamptz updated_at
  }
  tracking_events {
    bigint id PK
    timestamptz created_at PK
    bigint shipment_id FK
    text status
    text title
    text description
  }
  zone_method_fees {
    bigint zone_id PK, FK
    bigint delivery_method_id PK, FK
    numeric_12_2 fee
    timestamptz created_at
    timestamptz updated_at
  }
  zone_postcode_ranges {
    bigint id PK
    bigint zone_id FK
    int4range postcode_range
    timestamptz created_at
    timestamptz updated_at
  }
  delivery_zones ||--o{ delivery_zone_days : "zone_id"
  delivery_zones |o--o{ drivers : "home_zone_id"
  delivery_methods ||--o{ shipments : "delivery_method_id"
  drivers |o--o{ shipments : "driver_id"
  pickup_stores |o--o{ shipments : "pickup_store_id"
  slot_capacities ||--o{ slot_bookings : "slot_capacity_id"
  time_slots ||--o{ slot_capacities : "time_slot_id"
  delivery_zones ||--o{ slot_capacities : "zone_id"
  delivery_methods ||--o{ time_slots : "delivery_method_id"
  shipments ||--o{ tracking_events : "shipment_id"
  delivery_methods ||--o{ zone_method_fees : "delivery_method_id"
  delivery_zones ||--o{ zone_method_fees : "zone_id"
  delivery_zones ||--o{ zone_postcode_ranges : "zone_id"
```

| Foreign key | References | On delete | On update |
|---|---|---|---|
| `delivery_zone_days(zone_id)` | `delivery_zones` | CASCADE | CASCADE |
| `drivers(home_zone_id)` | `delivery_zones` | SET NULL | CASCADE |
| `shipments(delivery_method_id)` | `delivery_methods` | RESTRICT | CASCADE |
| `shipments(driver_id)` | `drivers` | SET NULL | CASCADE |
| `shipments(pickup_store_id)` | `pickup_stores` | RESTRICT | CASCADE |
| `slot_bookings(slot_capacity_id)` | `slot_capacities` | RESTRICT | CASCADE |
| `slot_capacities(time_slot_id)` | `time_slots` | CASCADE | CASCADE |
| `slot_capacities(zone_id)` | `delivery_zones` | CASCADE | CASCADE |
| `time_slots(delivery_method_id)` | `delivery_methods` | CASCADE | CASCADE |
| `tracking_events(shipment_id)` | `shipments` | CASCADE | CASCADE |
| `zone_method_fees(delivery_method_id)` | `delivery_methods` | CASCADE | CASCADE |
| `zone_method_fees(zone_id)` | `delivery_zones` | CASCADE | CASCADE |
| `zone_postcode_ranges(zone_id)` | `delivery_zones` | CASCADE | CASCADE |

References to other databases (logical, not enforced by PostgreSQL):

| Column | Points at |
|---|---|
| `slot_bookings.order_id` | `dm_order.orders.id` |
| `pickup_stores.inventory_store_id` | `dm_inventory.stores.id` |
| `shipments.order_id` | `dm_order.orders.id` |

Partitioned by month: `tracking_events`.  
Append-only (the app role can't UPDATE or DELETE): `tracking_events`.

## dm_review

5 tables, views: `product_review_summaries`, `review_cards`.

```mermaid
erDiagram
  review_comments {
    bigint id PK
    uuid public_id UK
    bigint review_id FK
    text author_type
    bigint author_id
    text author_name
    text body
    text status
    timestamptz created_at
    timestamptz updated_at
  }
  review_photos {
    bigint id PK
    bigint review_id FK
    smallint position
    text image_url
    integer width_px
    integer height_px
    timestamptz created_at
    timestamptz updated_at
  }
  review_replies {
    bigint review_id PK, FK
    text body
    text author_name
    bigint staff_member_id
    timestamptz created_at
    timestamptz updated_at
  }
  review_votes {
    bigint review_id PK, FK
    text voter_key PK
    timestamptz created_at
  }
  reviews {
    bigint id PK
    uuid public_id UK
    bigint product_id
    bigint customer_id
    bigint order_id
    text author_name
    smallint rating
    text title
    text body
    text language_code
    text status
    timestamptz created_at
    timestamptz updated_at
  }
  reviews ||--o{ review_comments : "review_id"
  reviews ||--o{ review_photos : "review_id"
  reviews ||--o| review_replies : "review_id"
  reviews ||--o{ review_votes : "review_id"
```

| Foreign key | References | On delete | On update |
|---|---|---|---|
| `review_comments(review_id)` | `reviews` | CASCADE | CASCADE |
| `review_photos(review_id)` | `reviews` | CASCADE | CASCADE |
| `review_replies(review_id)` | `reviews` | CASCADE | CASCADE |
| `review_votes(review_id)` | `reviews` | CASCADE | CASCADE |

References to other databases (logical, not enforced by PostgreSQL):

| Column | Points at |
|---|---|
| `reviews.product_id` | `dm_catalog.products.id` |
| `reviews.customer_id` | `dm_customer.customer_profiles.id` |
| `reviews.order_id` | `dm_order.orders.id` |
| `review_replies.staff_member_id` | `dm_identity.staff_members.id` |


## dm_care

6 tables, views: `claim_overviews`.

```mermaid
erDiagram
  claim_items {
    bigint id PK
    bigint claim_id FK
    bigint order_item_id
    smallint line_number
    text item_name
    integer quantity
    text reason
    numeric_12_2 amount
    timestamptz created_at
    timestamptz updated_at
  }
  claim_photos {
    bigint id PK
    bigint claim_id FK
    smallint position
    text image_url
    timestamptz created_at
    timestamptz updated_at
  }
  claim_resolutions {
    bigint claim_id PK, FK
    text decision
    numeric_12_2 refund_amount
    text refund_destination
    text reply
    bigint resolved_by_staff_id
    timestamptz created_at
    timestamptz updated_at
  }
  claims {
    bigint id PK
    citext claim_number UK
    bigint order_id
    citext order_number
    bigint customer_id
    text customer_name
    text requested_resolution
    text note
    timestamptz order_delivered_at
    timestamptz created_at
    timestamptz updated_at
  }
  contact_tickets {
    bigint id PK
    citext ticket_number UK
    bigint customer_id
    text sender_name
    citext sender_email
    text message
    text status
    bigint assigned_staff_id
    timestamptz created_at
    timestamptz updated_at
  }
  ticket_counters {
    date ticket_date PK
    integer last_number
    timestamptz created_at
    timestamptz updated_at
  }
  claims ||--o{ claim_items : "claim_id"
  claims ||--o{ claim_photos : "claim_id"
  claims ||--o| claim_resolutions : "claim_id"
```

| Foreign key | References | On delete | On update |
|---|---|---|---|
| `claim_items(claim_id)` | `claims` | CASCADE | CASCADE |
| `claim_photos(claim_id)` | `claims` | CASCADE | CASCADE |
| `claim_resolutions(claim_id)` | `claims` | CASCADE | CASCADE |

References to other databases (logical, not enforced by PostgreSQL):

| Column | Points at |
|---|---|
| `claims.order_id` | `dm_order.orders.id` |
| `claims.customer_id` | `dm_customer.customer_profiles.id` |
| `claim_items.order_item_id` | `dm_order.order_items.id` |
| `claim_resolutions.resolved_by_staff_id` | `dm_identity.staff_members.id` |
| `contact_tickets.customer_id` | `dm_customer.customer_profiles.id` |
| `contact_tickets.assigned_staff_id` | `dm_identity.staff_members.id` |


## dm_notification

6 tables, views: `unread_notification_counts`.

```mermaid
erDiagram
  customer_channel_preferences {
    bigint customer_id PK
    text topic PK
    text channel PK
    boolean is_enabled
    bigint source_version
    timestamptz created_at
    timestamptz updated_at
  }
  device_tokens {
    bigint id PK
    bigint customer_id
    text platform
    bytea token_hash UK
    bytea token_encrypted
    timestamptz last_seen_at
    timestamptz created_at
    timestamptz updated_at
  }
  notification_deliveries {
    bigint id PK
    timestamptz created_at PK
    bigint notification_id FK
    text channel
    text provider
    text provider_message_id
    text status
    smallint attempts
    text last_error
    timestamptz updated_at
  }
  notification_template_contents {
    bigint id PK
    bigint template_id FK
    text channel
    text language_code
    text subject
    text body
    text provider_template
    timestamptz created_at
    timestamptz updated_at
  }
  notification_templates {
    bigint id PK
    citext code UK
    text description
    timestamptz created_at
    timestamptz updated_at
  }
  notifications {
    bigint id PK
    uuid public_id UK
    bigint customer_id
    text notification_type
    bigint template_id FK
    text title
    text body
    text link_url
    citext order_number
    uuid source_event_id
    timestamptz read_at
    timestamptz created_at
    timestamptz updated_at
  }
  notifications ||--o{ notification_deliveries : "notification_id"
  notification_templates ||--o{ notification_template_contents : "template_id"
  notification_templates |o--o{ notifications : "template_id"
```

| Foreign key | References | On delete | On update |
|---|---|---|---|
| `notification_deliveries(notification_id)` | `notifications` | CASCADE | CASCADE |
| `notification_template_contents(template_id)` | `notification_templates` | CASCADE | CASCADE |
| `notifications(template_id)` | `notification_templates` | SET NULL | CASCADE |

References to other databases (logical, not enforced by PostgreSQL):

| Column | Points at |
|---|---|
| `notifications.customer_id` | `dm_customer.customer_profiles.id` |
| `customer_channel_preferences.customer_id` | `dm_customer.customer_profiles.id` |
| `device_tokens.customer_id` | `dm_customer.customer_profiles.id` |

Partitioned by month: `notification_deliveries`.  

## dm_audit

1 table.

```mermaid
erDiagram
  audit_events {
    bigint id PK
    timestamptz created_at PK
    uuid event_id
    text service_name
    text actor_type
    bigint staff_member_id
    text staff_name
    text role_code
    text action
    text detail
    text entity_type
    text entity_id
    jsonb before_state
    jsonb after_state
    text trace_id
  }
```

References to other databases (logical, not enforced by PostgreSQL):

| Column | Points at |
|---|---|
| `audit_events.staff_member_id` | `dm_identity.staff_members.id` |

Partitioned by month: `audit_events`.  
Append-only (the app role can't UPDATE or DELETE): `audit_events`.
