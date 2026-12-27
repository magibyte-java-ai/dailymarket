# DailyMarket DM 2.0 databases

This folder holds the production PostgreSQL schema behind the DM 2.0 API (`prototype/js/api-spec.js`, 139 endpoints): one database per Spring Boot microservice, as versioned migrations.

| Document | What it covers |
|---|---|
| [SCHEMA.md](SCHEMA.md) | Design standards, the relationships in each database, and which APIs each table serves |
| [ERD.md](ERD.md) | Entity-relationship diagrams (Mermaid) for all 14 databases, generated from the live schema |
| [create_databases.sql](create_databases.sql) | The `CREATE DATABASE` / `CREATE ROLE` commands, for running by hand or in CI |

## Create everything

You need **PostgreSQL 17 or newer** (tested on 19) and a user that can create roles and databases.

```powershell
powershell -ExecutionPolicy Bypass -File .\database\setup.ps1 -LoadSampleData
```

Windows blocks `.ps1` scripts by default ("running scripts is disabled on this system"). `-ExecutionPolicy Bypass` lifts that for this one run only, without changing your system setting. Add any options below after the script name.

"Connection refused" means nothing is listening on that port. Check which port your server uses (`Get-NetTCPConnection -State Listen | Where-Object LocalPort -ge 5432`) and pass it with `-Port`, for example `-Port 5433`.

"already exists … but no schema_migrations history" means a `dm_*` database is left over from the earlier draft. Add `-Reset` once to drop and rebuild them.

| Option | Default | Meaning |
|---|---|---|
| `-DbHost` / `-Port` | `localhost` / `5432` | Server to create the databases on |
| `-AdminUser` | `postgres` | User that creates roles and databases. The password comes from `PGPASSWORD`, or you're asked once. |
| `-Services order,payment` | all 14 | Only these services |
| `-LoadSampleData` | off | 3–5 connected test rows per table (`seed/sample/`) |
| `-LoadDemoData` | off | The prototype's full catalogue (103 products), opening stock and 106 reviews (`seed/demo/`) |
| `-Reset` | off | Drop and rebuild the chosen databases. **Deletes their data.** |
| `-RotatePasswords` | off | Give existing roles new passwords |

Load one data set or the other, not both. The script is safe to re-run: it applies only new migrations, and stops if an applied migration file was edited.

When it finishes, `database/.env.local` (git-ignored) holds each service's JDBC URL, users and passwords.

> **Upgrading from the earlier draft of this schema?** That draft (singular table names, money stored in sen) was never released, and its migrations were replaced. Run `powershell -ExecutionPolicy Bypass -File .\database\setup.ps1 -Reset -LoadSampleData` once.

## Folder layout

```
database/
  common/V1__platform.sql        extensions, triggers, partition + grant helpers, outbox/inbox/idempotency (every DB)
  <service>/V2__schema.sql       tables, constraints, indexes, views
  <service>/V3__reference_data.sql   production reference data (roles, delivery zones, tax rates…)
  seed/sample/<service>.sql      3–5 sample rows per table (-LoadSampleData)
  seed/demo/<service>.sql        full prototype catalogue (generated: node seed/generate-demo-seed.cjs)
  tools/generate-erd.cjs         regenerates ERD.md from the live databases
  create_databases.sql           CREATE ROLE / CREATE DATABASE commands
  setup.ps1                      creates roles + databases, applies migrations, loads data
```

## What gets created

| Database | Tables | Views |
|---|---|---|
| `dm_identity` | 8 | `staff_permissions` |
| `dm_customer` | 10 | `customer_consent_states` |
| `dm_catalog` | 19 | `product_cards`, `product_option_prices` |
| `dm_content` | 6 | `current_pages` |
| `dm_pricing` | 8 | `coupon_usage`, `active_promotions` |
| `dm_inventory` | 8 | `stock_availability` |
| `dm_order` | 12 | `order_summaries`, `order_item_details` |
| `dm_payment` | 6 | `payment_balances` |
| `dm_loyalty` | 8 | `wallet_balances`, `points_balances` |
| `dm_delivery` | 16 | `zone_delivery_options` |
| `dm_review` | 5 | `product_review_summaries`, `review_cards` |
| `dm_care` | 6 | `claim_overviews` |
| `dm_notification` | 6 | `unread_notification_counts` |
| `dm_audit` | 1 | n/a |

In total: 119 domain tables, 18 views and 92 foreign keys. Every database also has `outbox_events`, `inbox_events`, `idempotency_keys` and `schema_migrations`. Per-database relationships are in [SCHEMA.md](SCHEMA.md) and the diagrams in [ERD.md](ERD.md).

**Extensions** (standard contrib, trusted, so the owner role creates them):
- `pgcrypto`: token hashes
- `citext`: case-insensitive e-mails, codes and labels
- `pg_trgm`: fast `ILIKE` search
- `btree_gist`: exclusion constraints on postcode ranges and tax periods

## Design standards

- **Names:** plural `snake_case` tables, and the `pk`/`fk_`/`uq_`/`chk_`/`idx_`/`excl_` prefixes.
- **3NF:** translations, tags, channels and handling options live in their own tables. Balances, rating summaries, counts and statuses that can be derived are views. The three deliberate exceptions (order snapshots, stock/slot counters, cross-service display snapshots) are explained in [SCHEMA.md](SCHEMA.md).
- **Keys:** `bigint GENERATED ALWAYS AS IDENTITY`. API-exposed rows have a `public_id uuid`, and natural keys are `UNIQUE`.
- **Types:**
  - money is `numeric(12,2)` MYR and percentages `numeric(5,2)`
  - times are `timestamptz`
  - enumerations are `text` + `CHECK`, using the API's lower-case values
  - `jsonb` is used only for genuinely free-form data
- **Audit columns:** `created_at` and `updated_at` (trigger-maintained) on every mutable table.
- **Foreign keys:** every one states `ON DELETE` (CASCADE / RESTRICT / SET NULL) and `ON UPDATE CASCADE`. References to another service's data are indexed `bigint` columns, commented `→ dm_x.table.id`, because PostgreSQL can't enforce FKs across databases.
- **Business rules in the database:** CHECK constraints, exclusion constraints and triggers return the API's errors. For example: order totals, PDPA consent, OUT_OF_STOCK, SLOT_FULL, PROMO_USED_UP, OVER_REFUND, INSUFFICIENT_BALANCE, ALREADY_REVIEWED, OWN_CODE, WINDOW_CLOSED.
- **Least privilege:** the service connects as `dm_<svc>_app`, which has DML only. `APPEND-ONLY` tables (ledgers, histories, consents, audit) don't allow UPDATE or DELETE. App roles have `statement_timeout 5s`, `lock_timeout 2s` and `idle_in_transaction_session_timeout 30s`.
- **Encryption:** tax ids, card tokens, device tokens and MFA secrets are encrypted by the app (`*_encrypted bytea`). The rest is protected by encryption at rest and TLS.
- **Scale:**
  - an index on every FK
  - partial indexes for hot subsets
  - GIN trigram indexes for search
  - BRIN on time series
  - monthly partitions for high-volume logs (`stock_movements`, `order_status_history`, `gateway_messages`, `tracking_events`, `notification_deliveries`, `audit_events`)

## Using it from Spring Boot (Flyway)

```yaml
spring:
  datasource:
    url: ${DM_ORDER_DB_URL}
    username: ${DM_ORDER_APP_USER}
    password: ${DM_ORDER_APP_PASSWORD}
    hikari.maximum-pool-size: 20          # ≈ 2 × cores per pod; PgBouncer in front in production
  flyway:
    locations: filesystem:database/common,filesystem:database/order
    user: ${DM_ORDER_OWNER_USER}
    password: ${DM_ORDER_OWNER_PASSWORD}
    baseline-on-migrate: true
    baseline-version: 3                   # only when adopting a database created by setup.ps1
  jpa.hibernate.ddl-auto: validate        # Hibernate checks entities against the schema, never changes it
```

Entity mapping tips:
- `@GeneratedValue(strategy = IDENTITY)` for `id`.
- `BigDecimal` for `numeric` money.
- `OffsetDateTime` for `timestamptz`.
- Read-only `@Immutable` entities for the views.

## Changing the schema

- **Never edit an applied migration.** Add `V4__<what>.sql` to the service folder instead.
- **Use expand, then contract:** add, dual-write, backfill, switch reads, drop later.
- **Ship every new query with its index** in the same migration.
- **Keep the diagrams current:** after changing the schema, rebuild it and regenerate them:

```powershell
$env:PGHOST='localhost'; $env:PGUSER='postgres'; $env:PGPASSWORD='…'
node database/tools/generate-erd.cjs
```

## Jobs to schedule (as the owner role)

| Job | When | SQL |
|---|---|---|
| Create upcoming partitions | Monthly | `SELECT ensure_partitions(); SELECT apply_app_grants('dm_<svc>_app');` |
| Purge outbox / inbox / idempotency keys | Daily | `DELETE FROM outbox_events WHERE created_at < now() - interval '3 days';` (same for `inbox_events` at 14 days and expired `idempotency_keys`) |
| Release expired holds | Every minute | `stock_reservations`, `slot_bookings` and `checkout_sagas` past their expiry |
| Archive old partitions | Monthly | Detach partitions past retention and export them to S3 |

## Demo catalogue notes

`-LoadDemoData` loads the prototype's real catalogue:
- 9 categories, 29 subcategories and 103 products (69 weighed), with Chinese and Malay translations
- 1,419 sizes, 235 option prices and 136 photos
- opening stock at Mont Kiara
- 106 reviews, whose rating summaries match the prototype exactly

Regenerate it after the prototype's data changes: `node database/seed/generate-demo-seed.cjs`.

Findings from the prototype's data:
- **10 products have no photo:** fruit and vegetables that the prototype shows as emoji.
- **127 of the 129 photo files are WebP images** despite `.png`/`.jpg` names. They're stored as `image/webp`; fix the names or content types when you upload them to S3.
- **2 prototype reviews are skipped:** the same reviewer reviewed Salmon Fillet twice, which the one-review-per-customer rule doesn't allow.
