# DailyMarket DM 2.0 backend

These are the event-driven Java 21 / Spring Boot 3.5 microservices behind the DM 2.0 API: the 139 endpoints in `prototype/js/api.js` and `api-spec.js`. They serve the Next.js storefront and the React admin app through one gateway.

| Document | What it covers |
|---|---|
| [CONVENTIONS.md](CONVENTIONS.md) | Service map, package layout, coding rules, internal API contracts, event flows, config and testing. **Read before changing code.** |
| [../database/SCHEMA.md](../database/SCHEMA.md) | Tables per database, standards and the 3NF exceptions |
| [../database/ERD.md](../database/ERD.md) | Entity-relationship diagrams |
| [../docs/architecture/kafka-topics.md](../docs/architecture/kafka-topics.md) | Topic design (the authoritative names are in `platform-events/Topics.java`) |

## 1. Microservices (bounded contexts)

Each service owns exactly one PostgreSQL database (`database/<service>/`), so every table belongs to one service. No service reads another's database. They talk through `/internal/**` REST calls (circuit breaker + retry) and Kafka events (outbox → Debezium → Kafka → idempotent consumers).

| Service | Port | Owns: database tables | Owns: API (keys from api.js) |
|---|---|---|---|
| **api-gateway** | 8080 | Redis rate-limit buckets | Routing, JWT check, CORS, rate limits, circuit breakers |
| **dm-identity-app-service** | 8081 | `dm_identity`: users, user_social_logins, permissions, roles, role_permissions, staff_members, refresh_tokens, password_reset_tokens | auth.* (password, OTP, Google, GitHub, refresh), admin.staff.*, admin.roles.*, JWKS |
| **dm-customer-app-service** | 8082 | `dm_customer`: customer_profiles, customer_addresses, wishlist_items, consents, cookie_consents, notification_preferences, einvoice_profiles, payment_cards, data_export_requests, customer_notes | account.*, wishlist.*, admin.customers.* |
| **dm-catalog-app-service** | 8083 | `dm_catalog`: vendors, categories, subcategories, products, variants, tags, option groups/choices, images, media_assets, import jobs (+ translations) | catalog.* (categories, products, search), admin.products/media/categories/subcategories/options.*, **GraphQL** |
| **dm-content-app-service** | 8084 | `dm_content`: banners, faq_items, pages, page_versions (+ translations) | catalog.banners, content.*, admin.banners/content/faq.* |
| **dm-pricing-app-service** | 8085 | `dm_pricing`: coupons, coupon_redemptions, promotions, promotion_products, tax_rates, quote_snapshots (+ translations) | promos.list, catalog.promotions, admin.promotions/coupons.*, quotes |
| **dm-inventory-app-service** | 8086 | `dm_inventory`: stores, inventory_settings, stock_levels, stock_buckets, stock_reservations, stock_movements, stock_alerts, stock_alert_channels | stock.notify/unnotify, admin.inventory.*, availability |
| **dm-cart-app-service** | 8087 | **Redis** (`cart:{id}` hashes) | cart.*, promos.apply/remove, checkout.applyRewards |
| **dm-order-app-service** | 8088 | `dm_order`: orders, order_items, order_item_options, order_status_history, order_fulfillments, order_fulfillment_handling, order_adjustments, order_discounts, order_notes, einvoice_requests, order_documents, checkout_sagas | checkout.validate, orders.*, admin.orders.*, admin.dashboard, admin.reports.* |
| **dm-payment-app-service** | 8089 | `dm_payment`: payment_providers, payment_settings, payment_intents, payment_transactions, gateway_messages, refunds | payments.*, admin.orders.refund |
| **dm-loyalty-app-service** | 8090 | `dm_loyalty`: loyalty_settings, wallet_accounts, wallet_transactions, points_accounts, points_transactions, referral_codes, referrals, referral_invites | wallet.get, points.get, referral.*, admin.customers.wallet |
| **dm-delivery-app-service** | 8091 | `dm_delivery`: delivery_settings, methods, zones, zone days/postcodes/fees, locations, time_slots, blackout_dates, handling_options, slot_capacities, slot_bookings, pickup_stores, drivers, shipments, tracking_events | delivery.*, orders.track, admin.delivery.*, admin.orders.assignDriver |
| **dm-review-app-service** | 8092 | `dm_review`: reviews, review_replies, review_photos, review_comments, review_votes | catalog.reviews, reviews.*, admin.reviews.* |
| **dm-care-app-service** | 8093 | `dm_care`: claims, claim_items, claim_photos, claim_resolutions, contact_tickets, ticket_counters | contact.send, claims.*, admin.claims.* |
| **dm-notification-app-service** | 8094 | `dm_notification`: notification_templates, template contents, notifications, notification_deliveries, customer_channel_preferences, device_tokens | notifications.* |
| **dm-audit-app-service** | 8095 | `dm_audit`: audit_events | admin.audit.list |

Every database also has `outbox_events`, `inbox_events`, `idempotency_keys` and `flyway_schema_history`. The full endpoint-by-endpoint gateway routing is in `api-gateway/.../RoutesConfig.java`.

### The checkout saga

```mermaid
sequenceDiagram
  participant W as Storefront
  participant O as dm-order-app-service
  participant P as dm-payment-app-service
  participant I as inventory
  participant L as loyalty
  participant D as delivery
  W->>O: POST /orders (Idempotency-Key)
  O->>O: cart, catalog, delivery fee, pricing quote, stock check (sync, circuit breakers)
  O->>O: INSERT order + outbox(order.placed) in one transaction
  O-->>I: order.placed → reserve stock (or reservation.failed)
  O-->>L: order.placed → spend points / wallet
  O-->>D: order.placed → book slot, create shipment
  W->>P: POST /payments/ipay88 → gateway → PATCH /orders/:id/payment
  P-->>O: payment.authorized → confirmed  (payment.failed → canceled → everyone compensates)
  D-->>O: shipment.updated → in_transit / delivered
  O-->>P: order.adjusted / order.delivered → capture final amount
  O-->>L: order.delivered → release earned points, referral reward
```

## 2. Project structure

```
dm-app-services/
  pom.xml                         parent: Spring Boot 3.5.16, Spring Cloud 2025.0.3, Java 21
  platform/
    platform-events/              Kafka topic names + event payload records (the contracts)
    platform-core/                ApiResponse/PageQuery/BulkResult, RFC 7807 errors, JWT security,
                                  service clients, Kafka DLT handler, dm-platform[-profile].yml defaults
    platform-persistence/         JPA/Flyway, OutboxPublisher, InboxGuard, Idempotency-Key filter, AdminAudit
  api-gateway/                    Spring Cloud Gateway (WebFlux)
  services/dm-<name>-app-service/
    src/main/java/com/dailymarket/<name>/
      config/ controller/ service/ repository/ domain/ dto/ mapper/ event/ client/ exception/ [graphql/]
    src/main/resources/application.yml, application-{dev,staging,prod}.yml
    src/test/java/...             unit (Mockito) + @WebMvcTest (+ @GraphQlTest in catalog)
  docker/                         postgres init, Debezium connector registration
  docker-compose.yml, Dockerfile, .env.example
  tools/mint-dev-token.cjs        dev-only JWT minting for testing one service
```

The Flyway migrations are **not** copied into the code tree. The build copies `../database/common` and `../database/<service>` into each jar, so `database/` stays the single source of truth.

## 3. Build and run

**Requirements:**
- JDK 21. `JAVA_HOME` must point to it; this machine's default is JDK 17.
- Maven 3.8+.
- For the full stack, Docker with about 8 GB of RAM.

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.13.0.3'
cd dm-app-services
mvn install                      # builds and runs every test
```

**Everything in Docker:**

```powershell
cd dm-app-services
copy .env.example .env           # set the passwords in .env
docker compose up -d --build
```

The stack starts PostgreSQL 17, Kafka (KRaft), Debezium Kafka Connect, Redis, Jaeger, the gateway and the 15 services.

| What | Where |
|---|---|
| API | http://localhost:8080/v1 |
| Swagger (each service) | http://localhost:808x/swagger-ui.html |
| GraphiQL | http://localhost:8083/graphiql |
| Traces | http://localhost:16686 |

Data notes:
- The databases start empty apart from the reference data in each `V3__reference_data.sql`.
- To add sample data, run `..\database\setup.ps1 -Port 55433 -LoadSampleData` against the compose PostgreSQL, after the services have migrated.

**One service against your local PostgreSQL** (created by `database/setup.ps1`):

```powershell
$env:DB_URL='jdbc:postgresql://localhost:5433/dm_order'; $env:DB_USERNAME='dm_order_app'; $env:DB_PASSWORD='<from database/.env.local>'
$env:DB_MIGRATION_USERNAME='dm_order'; $env:DB_MIGRATION_PASSWORD='<owner password>'
java -jar services/dm-order-app-service/target/dm-order-app-service-2.0.0-SNAPSHOT.jar --spring.profiles.active=dev
```

Flyway adopts a database built by `setup.ps1` (baseline 2 or 3) and applies only newer migrations, such as `identity/V4__github_social_login.sql`.

## 4. Configuration

| Item | Where it lives |
|---|---|
| Profiles | `dev` (local and compose), `staging`, `prod` |
| Shared defaults | `platform-core/src/main/resources/dm-platform*.yml`, loaded with the lowest precedence |
| Per-service settings | `application*.yml` in each service |
| Secrets | Environment variables only (`DB_*`, `DM_JWT_*`, `DM_INTERNAL_TOKEN`, `IPAY88_*`, `GOOGLE_*`, `GITHUB_*`, encryption keys, see CONVENTIONS §6). Staging and prod refuse to start without the required ones. |

## 5. External integrations (configured by environment variables)

Every integration is behind an interface. It is log-only or sandbox in `dev`, and switched on per environment; credentials only come from the environment or the AWS default chain.

| Integration | Service | Switch / settings |
|---|---|---|
| OTP codes and login limits in Redis | identity | `IDENTITY_STATE_STORE` (redis, the default; memory; dev = auto), `REDIS_HOST/PORT/PASSWORD` |
| Google (code flow) / GitHub sign-in | identity | `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET` |
| E-mail (SES v2), SMS (SNS), push (FCM HTTP v1), WhatsApp (Meta Cloud API) | notification | `NOTIFY_<CHANNEL>_PROVIDER` = log, ses, sns, fcm or whatsapp, plus `SES_FROM_ADDRESS`, `FCM_CREDENTIALS_JSON`, `WHATSAPP_TOKEN`, `WHATSAPP_PHONE_NUMBER_ID`… Sent after commit, with retries. |
| iPay88: entry form, requery, BackendPost, void, capture, refund | payment | `IPAY88_MERCHANT_CODE/KEY`, `IPAY88_SANDBOX`, `IPAY88_REQUERY_URL`, `IPAY88_CAPTURE_URL`, `_VOID_URL`, `_REFUND_URL`, `IPAY88_STOREFRONT_RETURN_URL` |
| LHDN MyInvois e-Invoice | order | `MYINVOIS_ENABLED`, `MYINVOIS_CLIENT_ID/SECRET`, `MYINVOIS_ON_BEHALF_OF`, `MYINVOIS_SELLER_*` (pre-production URL by default) |
| PDF receipts and packing slips (OpenPDF 3.0.8) | order | `DM_DOCUMENTS_STORAGE` = local or s3, `DM_DOCUMENTS_*` |
| Product, banner, review and claim photos on S3 | catalog, review, care | `MEDIA_STORAGE=s3`, `MEDIA_S3_BUCKET`, `MEDIA_S3_REGION`, `MEDIA_CDN_URL` / `MEDIA_PUBLIC_BASE_URL` |
| Data export (PDPA) worker | customer | `EXPORT_STORAGE` = local or s3, `EXPORT_*` |

**Check before going live:**
- The iPay88 capture, void and refund form fields must be confirmed against your merchant's iPay88 guide.
- The MyInvois buyer-ID scheme needs business sign-off.
- PDFs use Helvetica, so Chinese product names need an embedded CJK font.

## 6. Known gaps

- Nothing registers push-notification device tokens yet: there is no endpoint, and it needs a KMS or `NOTIFY_PUSH_TOKEN_KEY`.
- Live driver location (`live` on tracking) is null until a GPS feed exists.
- No job times out unpaid orders.
- For FPX and e-wallet payments, extra weight found at packing is logged as a shortfall. Only cards draw it from the payment hold.
- The admin customers list sorts by spend, orders and last order in memory, for up to `ADMIN_CUSTOMERS_MAX_SORT_ROWS` customers (default 5,000). Larger catalogues need an order-stats projection.
- The cart's Redis Lua scripts have only been unit-tested; they haven't run against a real Redis (single node or cluster).
- Migrations added after the first release are written to be re-runnable, so a database built by `database/setup.ps1` and then adopted by Flyway works either way:
  - catalog V4, content V3, pricing V4, delivery V4, identity V4
  - review V3, care V3, order V3
