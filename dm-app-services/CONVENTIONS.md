# DM 2.0 backend conventions

Read this before adding code to any service. The shared libraries under `platform/` already handle the cross-cutting parts. Services reuse them and never reimplement them.

## 1. Services and ports

| Service | Port | Database | Owns (API keys from `prototype/js/api.js`) |
|---|---|---|---|
| api-gateway | 8080 | Redis (rate limits) | routing only |
| dm-identity-app-service | 8081 | `dm_identity` | `auth.*`, `admin.staff.*`, `admin.roles.*`, JWKS |
| dm-customer-app-service | 8082 | `dm_customer` | `account.*` (me, addresses, consents, cookies, einvoiceProfile, cards, export, delete), `wishlist.*`, `admin.customers.*` except `.wallet` |
| dm-catalog-app-service | 8083 | `dm_catalog` | `catalog.categories/products/product/search/suggestions`, `admin.products.*`, `admin.media.upload`, `admin.categories.*`, `admin.subcategories.*`, `admin.options.*`, **GraphQL** `/graphql` |
| dm-content-app-service | 8084 | `dm_content` | `catalog.banners`, `content.faq`, `content.page`, `admin.banners.*`, `admin.content.save`, `admin.faq.save` |
| dm-pricing-app-service | 8085 | `dm_pricing` | `promos.list`, `catalog.promotions`, `admin.promotions.*`, `admin.coupons.*` |
| dm-inventory-app-service | 8086 | `dm_inventory` | `stock.notify/unnotify`, `admin.inventory.*` |
| dm-cart-app-service | 8087 | **Redis** | `cart.*`, `promos.apply/remove`, `checkout.applyRewards` |
| dm-order-app-service | 8088 | `dm_order` | `checkout.validate`, `orders.create/mine/get/reorder/cancel/receipt`, `admin.orders.*` except refund + driver, `admin.dashboard`, `admin.reports.*` |
| dm-payment-app-service | 8089 | `dm_payment` | `payments.methods/start/update`, `admin.orders.refund` |
| dm-loyalty-app-service | 8090 | `dm_loyalty` | `wallet.get`, `points.get`, `referral.*`, `admin.customers.wallet` |
| dm-delivery-app-service | 8091 | `dm_delivery` | `delivery.*` (locations, setLocation, quote, calendar, slots, pickupStores), `orders.track`, `admin.delivery.*`, `admin.orders.assignDriver` |
| dm-review-app-service | 8092 | `dm_review` | `catalog.reviews`, `reviews.*`, `admin.reviews.*` |
| dm-care-app-service | 8093 | `dm_care` | `contact.send`, `claims.*`, `admin.claims.*` |
| dm-notification-app-service | 8094 | `dm_notification` | `notifications.*` (list, read, prefs, send) |
| dm-audit-app-service | 8095 | `dm_audit` | `admin.audit.list` |

Paths are exactly those in `prototype/js/api.js`, without the `/v1` prefix (the gateway strips it). Request and response shapes follow `prototype/js/api-spec.js`.

## 2. Package layout (every service)

```
com.dailymarket.<svc>
  <Svc>ServiceApplication.java
  config/        @Configuration, @ConfigurationProperties records
  controller/    @RestController: storefront (*Controller) and admin (Admin*Controller); internal (Internal*Controller)
  service/       business logic, @Transactional boundaries, publishes events
  repository/    Spring Data JPA repositories (+ JdbcTemplate/native queries for reports)
  domain/        JPA entities and enums (DbEnum)
  dto/           Java records: requests (validated) and responses
  mapper/        MapStruct mappers entity ⇄ dto
  event/         Kafka listeners (consumers); producers go through OutboxPublisher in service/
  client/        adapters for other services (RestClient + Resilience4j)
  exception/     service-specific exceptions (only if ApiException isn't enough)
  graphql/       (catalog only) @QueryMapping / @SchemaMapping / @BatchMapping controllers
```

## 3. Rules

**Layering.** The rule is Controller → Service → Repository. Controllers do HTTP only: bind, validate, call one service method, wrap the result. Services own transactions and rules. Repositories never leak outside services.

**DTOs.**
- Requests and responses are Java `record`s in `dto/`, never entities.
- Mapping uses MapStruct `@Mapper` (Spring component model is the default via a compiler arg), or a small static factory when the mapping is trivial.
- For large response records, add Lombok `@Builder` (Builder pattern).

**Responses.**
- Success bodies use `ApiResponse.of(x)`, or `ApiResponse.page(page, mapper)` for lists.
- Status codes:

  | Situation | Status |
  |---|---|
  | GET | 200 |
  | POST that creates | 201 + `Location` |
  | PUT/PATCH | 200 |
  | DELETE | 204 |
  | Action endpoints (`/cancel`, `/reorder`…) | 200 |

**Errors.**
- Throw `ApiException` (`notFound`, `validation`, `businessRule("OUT_OF_STOCK", "...")`, `conflict`, `forbidden`). The platform turns it into RFC 7807 `application/problem+json` with `code`, `reason`, `fields` and `traceId`.
- Database rule violations are translated automatically, e.g. `OVER_REFUND: ...` becomes 422 OVER_REFUND.
- Map named unique constraints to friendly reasons in `dm.errors.constraints` (application.yml).
- Use Jakarta Bean Validation on request records with `@Valid`.

**Security.**
- Use `@PreAuthorize(Roles.IS_ADMIN)` on admin controllers and `@PreAuthorize(Roles.IS_CUSTOMER)` on customer-only endpoints.
- "Shopper" endpoints (guest or customer) are listed in `dm.security.public-paths` and take `CurrentUser user`, which is anonymous for guests.
- "Public" endpoints are listed in `dm.security.public-paths` too.
- The customer id is the user id: `user.requireCustomerId()`.
- Always check ownership. A customer can only see their own orders, addresses and so on. Return 404 (not 403) for someone else's resource.

**IDs in URLs.** Never expose bigint ids. Use natural keys (product slug, order number `DM-888801`, coupon code, page slug) or `public_id` UUIDs.

**Persistence.**
- Entities extend `AuditedEntity` (created_at + updated_at) or `CreatedAtEntity` (append-only tables).
- IDs: `@Id @GeneratedValue(strategy = GenerationType.IDENTITY) Long id;`. Set `public_id` in Java (`UUID.randomUUID()` in the constructor or `@PrePersist`).
- Column type mapping:

  | Column | Java mapping |
  |---|---|
  | money `numeric(12,2)` | `BigDecimal` with `@Column(precision = 12, scale = 2)` |
  | `timestamptz` | `OffsetDateTime` |
  | `date` | `LocalDate` |
  | `jsonb` | `@JdbcTypeCode(SqlTypes.JSON)` on a record, `Map` or `List` field |
  | `citext` | `@Column(columnDefinition = "citext")` |
  | `bytea` | `byte[]` |
  | `text[]` | `@JdbcTypeCode(SqlTypes.ARRAY) String[]`, or `List<String>` |
  | text+CHECK enums | a Java enum implementing `DbEnum`, with a nested `@jakarta.persistence.Converter(autoApply = true)` subclass of `DbEnum.Converter` (write the annotation fully qualified: inside the enum, plain `@Converter` resolves to `DbEnum.Converter`). Converters don't apply to `@Id` fields; map those as `String`. |

- **citext lookups:** a bound `varchar` parameter makes PostgreSQL compare as case-sensitive text. Look up citext columns with a native query and `CAST(:email AS citext)`.

- Views are read-only entities: `@Entity @Immutable @Table(name = "order_summaries")`.
- Partitioned tables (e.g. `order_status_history`) have a composite PK (id, created_at). Map `id` as the `@Id` and insert normally.
- `spring.jpa.hibernate.ddl-auto=validate`. Hibernate checks every entity against the real schema at startup, so the service must boot against the database (see §7).
- Optimistic locking: if a table has a `version` column, map it with `@Version`. The platform returns 409 STALE_UPDATE.
- Hot counters (stock, slot capacity, coupon uses) use atomic SQL (`UPDATE … SET x = x - :q WHERE x >= :q`), never read-modify-write.

**Events (Outbox pattern, never KafkaTemplate in business code).**
- Inside the `@Transactional` service method that changes data, call `outbox.publish(aggregateType, aggregateId, EventTypes.X, new XEvent(...))`.
- Debezium publishes the row to `dm.<service>.<eventType>.v1`. Payload records and topic names are in `platform-events` (`Topics`, `EventTypes`, `*Events`). Never invent a payload shape locally; add it to platform-events.
- Consumers:

  ```java
  @KafkaListener(topics = Topics.ORDER_PLACED)
  @Transactional
  public void onOrderPlaced(ConsumerRecord<String, String> record) {
      if (!inbox.firstTime("inventory.order-placed", events.eventId(record))) return;
      var e = events.read(record, OrderEvents.OrderCreatedEvent.class);
      ...
  }
  ```

  `events` is `EventReader` and `inbox` is `InboxGuard`. Failures retry 3 times with back-off, then go to `<topic>.DLT`. Throw `NonRetryableApiException.wrapIfClientError(ex)` for business refusals that will never succeed.
- Admin changes: also call `adminAudit.record("product.update", "product", slug, "Changed price…", details)` in the same transaction. dm-audit-app-service stores it.
- Customers are messaged by publishing `NotificationRequestedEvent` (event type `notification.requested`, aggregate `notification`), or dm-notification-app-service consumes the domain event directly (see §5).

**Synchronous calls (Circuit Breaker + Retry).** Put these in `client/` adapters only:

```java
@Component
public class PricingClient {
    private final RestClient http;
    public PricingClient(ServiceClients clients) { this.http = clients.forService("pricing"); }

    @CircuitBreaker(name = "pricing") @Retry(name = "pricing")
    public QuoteResponse quote(QuoteRequest r) {
        return http.post().uri("/internal/quotes").body(r).retrieve().body(QuoteResponse.class);
    }
}
```

- URLs come from `dm.clients.<name>.url`.
- Read-path calls can add `fallbackMethod` that degrades gracefully (e.g. no rating summary). Write-path calls must not fake success.
- The caller's `Authorization`, `Accept-Language` and `X-Cart-Id` headers are forwarded automatically.

**Idempotency.** Clients send `Idempotency-Key` on unsafe calls (place order, start payment, refund, wallet adjust). The platform filter replays the first response; no code is needed in services.

**i18n.** Read `Accept-Language` (`en`, `zh`, `ms`; default `en`) with a `@RequestHeader(value = "Accept-Language", required = false)` parameter or `LocaleContextHolder`. Fall back to English when a translation row is missing.

**Storefront performance (Next.js SSR/SSG).** Public catalogue and content GETs set `Cache-Control: public, max-age=60, stale-while-revalidate=300` and support ETags (`ShallowEtagHeaderFilter` on those paths). Never cache anything personal.

**Admin tables (React + Ant Design).**
- Every admin list takes `PageQuery` (`page`, `pageSize`, `sort=field,desc`) plus endpoint filters (`q`, `status`, `from`, `to`…), and returns `ApiResponse.page(...)` with `meta { page, pageSize, total }`.
- Sort fields are whitelisted with `PageQuery.toPageable(Map.of("createdAt", "createdAt", ...), defaultSort)`.
- Bulk operations return `BulkResult`.

## 4. Internal APIs (service → service, `/internal/**`, never routed by the gateway)

These are the only synchronous contracts between services. Implement them exactly, since other services' clients depend on them.

### dm-catalog-app-service
- `POST /internal/products/snapshot` body `{ "slugs": ["wild-grouper"] }` → `ApiResponse<List<ProductSnapshot>>`. Unknown slugs are omitted. ProductSnapshot:

  ```
  ProductSnapshot { productId, slug, name, image, categorySlug, subcategorySlug, soldByWeight, active,
                    variants: [ { variantId, code, label, grams, price, compareAt, sku, pricePoint } ],
                    optionGroups: [ { code, label, type: "single|multi", choices: [ { code, label, price } ] } ] }
  ```

  Names are in the caller's `Accept-Language`.
- `POST /internal/products/by-ids` body `{ "ids": [1,2] }` → same ProductSnapshot list (used by review and order).

### dm-pricing-app-service
- `POST /internal/quotes` body QuoteRequest:

  ```
  { customerId?, couponCode?, shipping, pointsUsed, pointsAmount, walletAmount, persist: false,
    lines: [ { productId, productSlug, categorySlug, variantId, quantity, unitPrice, optionsPrice, lineTotal } ] }
  ```

  → `ApiResponse<QuoteResponse>`:

  ```
  { quoteId?, subtotal, discount, promotions: [ { id, name, amount } ], promoTotal, shipping, sst, taxRate,
    pointsUsed, pointsAmount, walletAmount, total, couponCode, couponValid, couponMessage }
  ```

  The rule is `total = subtotal − discount − promoTotal + shipping + sst − pointsAmount − walletAmount`, never below 0. `persist: true` stores `quote_snapshots` and returns `quoteId`.
- `POST /internal/coupons/validate` body `{ code, customerId?, subtotal }` → `{ valid, code, title, label, type, value, reason }`. `reason` is e.g. PROMO_EXPIRED, PROMO_USED_UP, MIN_SPEND.

### dm-inventory-app-service
- `POST /internal/availability` body `{ "lines": [ { productId, variantId, quantity, grams } ] }` → `[ { productId, variantId, unit, available, inStock, low } ]`.

### dm-delivery-app-service
- `POST /internal/delivery/fee` body `{ customerId?, postcode?, method, subtotal, date?, slotCode?, pickupStoreCode? }` → `{ fee, freeOver, available, slotAvailable, zoneId, reason }`.
- `GET /internal/customers/{customerId}/location` → `{ postcode, zoneId, zoneName, label }`, or 404 if not set.

### dm-loyalty-app-service
- `GET /internal/customers/{customerId}/balances` → `{ walletBalance, pointsAvailable, pointValue, minPointsToRedeem, maxRedeemRatio }`. `pointValue` is RM per point (from loyalty_settings).

### dm-cart-app-service
- `GET /internal/carts/{cartId}` → the same Cart shape as `GET /cart`, plus `customerId`, the selected lines with `productId`, `variantId`, `sku`, and `meta { couponCode, usePoints, useWallet, substitutionDefault }`. `cartId` is the guest cart id or `c-<customerId>`.

### dm-order-app-service
- `GET /internal/orders/{orderNumber}`:

  ```
  { orderId, publicId, orderNumber, customerId, status, createdAt, deliveredAt, paymentMethod, total,
    fulfilment { type, method, date, slotCode, postcode },
    contact { fullName, email, phone },          // for guest tracking checks (delivery)
    items: [ { orderItemId, productId, variantId, name, quantity, lineTotal } ] }
  ```

- `GET /internal/orders/by-id/{orderId}` → same.

### dm-customer-app-service
- `GET /internal/customers/{customerId}` → `{ customerId, fullName, email, phone, language, status, location? }`. `location` is `{ postcode, zoneId, label }` from `customer_profiles.location_*`, or null.
- `PUT /internal/customers/{customerId}/location` body `{ postcode, zoneId, label }` → 204. dm-delivery-app-service's `PUT /me/location` saves through this.

### dm-identity-app-service
- `PATCH /internal/users/{userId}/status` body `{ "status": "active|blocked" }` → 204 (dm-customer-app-service's admin update).

### dm-review-app-service
- `POST /internal/reviews/summaries` body `{ "productIds": [1,2] }` → `[ { productId, reviewCount, averageRating, distribution: {"5":n,…}, withMedia } ]`.
- `GET /internal/products/{productId}/reviews?limit=5` → `[ ReviewView ]` (the same item shape as `GET /products/:id/reviews`).

### dm-payment-app-service
- `GET /internal/payments/by-order/{orderId}` → `{ method, status, authorized, captured, voided, refunded, refunds: [ { id, amount, to, status, at } ] }`.

Responses of internal endpoints are wrapped in `ApiResponse` like public ones (`data`).

## 5. Event flows (who publishes, who consumes)

| Event (topic constant) | Producer | Consumers and what they do |
|---|---|---|
| `USER_REGISTERED` | identity | customer: create profile + default prefs. loyalty: wallet and points accounts, referral code, referral if a code was used. notification: welcome. |
| `CUSTOMER_DELETED` | customer | identity: anonymise the user and revoke tokens. review: anonymise the author. notification: delete. loyalty: freeze. |
| `PRODUCT_CHANGED`, `CATEGORY_CHANGED` | catalog | (search projector, cache eviction: future) |
| `REVIEW_SUMMARY_CHANGED` | review | catalog: store the rating snapshot shown on product cards (if the schema has those columns) |
| `STOCK_CHANGED` | inventory | catalog: in-stock flag snapshot (if the schema has it) |
| `STOCK_RESTOCKED` | inventory | inventory itself publishes `notification.requested` for each `stock_alerts` subscriber |
| `ORDER_PLACED` | order | inventory: reserve stock, or publish `STOCK_RESERVATION_FAILED`. pricing: coupon redemption. loyalty: debit points and wallet used, pending points to earn. delivery: book slot and create shipment. cart: remove ordered lines. notification: order confirmation. |
| `STOCK_RESERVATION_FAILED` | inventory | order: cancel with reason OUT_OF_STOCK (→ `ORDER_CANCELED`) |
| `PAYMENT_AUTHORIZED` / `PAYMENT_FAILED` | payment | order: status confirmed, or cancel (→ `ORDER_CANCELED`) |
| `ORDER_STATUS_CHANGED` | order | notification: status update. delivery: packed → ready for pickup / out for delivery. |
| `ORDER_ADJUSTED` | order | payment: capture the final amount / refund the difference / change the COD amount |
| `ORDER_CANCELED` | order | inventory: release. pricing: release coupon. loyalty: reverse points and wallet. delivery: release slot, cancel shipment. payment: void or refund. notification. |
| `SHIPMENT_UPDATED` | delivery | order: in_transit / delivered (and publishes `ORDER_DELIVERED`). notification. |
| `ORDER_DELIVERED` | order | loyalty: release pending points, referral reward on the first delivered order. review: mark the customer eligible to review these products. |
| `REFUND_COMPLETED` | payment | order: record the refund. loyalty: credit the wallet when destination = wallet. notification. |
| `CLAIM_OPENED` / `CLAIM_RESOLVED` | care | payment: refund when settlement = original. loyalty: wallet credit when settlement = wallet. notification. |
| `WALLET_CHANGED`, `POINTS_CHANGED`, `REFERRAL_REWARDED` | loyalty | notification |
| `notification.requested` (pattern) | any | notification: create the notification and deliver it on the customer's channels |
| `admin.action` (pattern) | every service | audit: store in audit_events |

Inbox consumer names are `<service>.<event>`, e.g. `loyalty.order-placed`.

## 6. Configuration (Twelve-Factor)

Each service has `application.yml` (name, port, datasource, its public paths, clients, constraint messages) and `application-dev.yml`, `application-staging.yml`, `application-prod.yml`. Profile files override only what differs: URLs, pool sizes, log levels. Shared defaults live in `platform-core/src/main/resources/dm-platform*.yml` and load with the lowest precedence.

Every secret comes from the environment:

| Variable | Meaning |
|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Runtime connection (`dm_<svc>_app`) |
| `DB_MIGRATION_USERNAME`, `DB_MIGRATION_PASSWORD` | Flyway (`dm_<svc>`, the schema owner) |
| `KAFKA_BOOTSTRAP_SERVERS` | Kafka brokers |
| `DM_JWT_JWKS_URI`, `DM_JWT_ISSUER`, `DM_JWT_AUDIENCE` | Token validation |
| `DM_JWT_PRIVATE_KEY` | identity only: PKCS#8 PEM used to sign tokens |
| `DM_INTERNAL_TOKEN` | Shared secret for /internal/** in staging and prod |
| `<SVC>_SERVICE_URL` | e.g. `PRICING_SERVICE_URL`: other services' base URLs |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD` | cart and gateway |
| `OTEL_EXPORTER_OTLP_ENDPOINT`, `TRACING_SAMPLE_RATE` | Tracing |

`spring.flyway.baseline-version` is the highest migration that `database/setup.ps1` applied:
- **3** for identity, catalog, pricing, inventory, payment, loyalty, delivery and notification (they have `V3__reference_data.sql`)
- **2** for the others

Profiles: `dev` (local and docker-compose), `staging` and `prod` (Kubernetes). JSON logs (ECS) in staging and prod.

## 7. Build and test

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.13.0.3'      # Java 21 is required
cd dm-app-services
mvn -q -DskipTests install                                     # everything
mvn -q -f services/dm-order-app-service/pom.xml package               # one service (after the platform is installed)
```

- **Unit tests:** JUnit 5 + Mockito for services (rules, totals, state transitions), and `@WebMvcTest` for controller contracts (validation, status codes, security with `spring-security-test` `jwt()`).
- **Boot test against the real schema:** run the service against PostgreSQL with the database built by `database/setup.ps1 -LoadSampleData`, because Hibernate `validate` fails on any entity/column mismatch.
- **Local tokens:** generate a dev key pair with `node dm-app-services/tools/mint-dev-token.cjs --generate <dir>`. Start the service with `DM_JWT_PUBLIC_KEY` set to the public key, and mint tokens with `--key <dir>/dev-private.pem --sub 1 --roles CUSTOMER`. Sample customer ids are 1–4; staff are in `dm_identity.staff_members`.
