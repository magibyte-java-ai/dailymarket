# DailyMarket web app: conventions

React 19 + TypeScript (strict) + Vite + Tailwind CSS 4 + TanStack Query 5 + React Router 7. It covers the storefront and the admin back office in one app, built from the HTML prototype in `../prototype` (the source of truth for screens, flows, copy and behaviour) and its API contract (`../prototype/js/api.js`, `api-spec.js`).

## Run

```powershell
cd dm-app-web
npm install
npm run dev        # mock API (MSW): no backend needed, data from the prototype
npm run dev:live   # real API: /v1 is proxied to the Spring Cloud Gateway (http://localhost:8080)
npm test           # vitest
npm run build      # type-check + production build
```

**Mock-mode demo accounts:**

| Who | Login |
|---|---|
| Customer | `dailymart@gmail.com` / `password123`, or OTP to `0102486720` with code `1234` |
| Owner (all permissions) | `admin@dailymarket.com.my` / `admin123` |
| Packer (orders + inventory only) | `packer@dailymarket.com.my` / `packer123` |

Mock data persists in localStorage. Admin › Settings resets it.

## Production image

A plain `npm run build` makes the demo (mock data) version. For real deployments build the Docker image, which always uses the live API:

```powershell
docker build -t dm/dm-app-web --build-arg VITE_SUPPORT_WHATSAPP=<number> dm-app-web
```

| Setting | When | Meaning |
|---|---|---|
| `VITE_SUPPORT_WHATSAPP` | build | Support WhatsApp number, digits only with country code. The default in `.env` is a placeholder. |
| `API_GATEWAY_URL` | run | Where nginx sends `/v1` (default `http://api-gateway:8080`). |
| `CSP_IMG_SRC` | run | Where photos may load from. Default `https:`; narrow it to the photo CDN. Against the local Docker backend use `https: http://localhost:*`. |
| `CSP_FORM_ACTION` | run | Payment page the browser may post to. Default `https://*.ipay88.com.my`; confirm it with the iPay88 merchant guide. |

- Security headers are in `nginx-security-headers.inc.template`. A new external script, font or API host must be added there, or the browser blocks it.
- `/healthz` is for load balancer probes. TLS ends at the load balancer, which must send `X-Forwarded-Proto`.

## Folder layout

```
src/
  app/            App, router (lazy routes), layouts (Storefront, Account, Admin), error pages
  api/            client (api, apiPage, apiBlob), errors (ApiError), endpoints (generated), types (shared models), session, queryClient
  auth/           AuthProvider (useAuth), guards (RequireCustomer, RequireAdmin)
  i18n/           I18nProvider, useI18n().t, registerStrings, dictionary.json (prototype zh/ms)
  components/ui/      shadcn/ui primitives (Radix): Button, Dialog, Select, Tabs, Sheet, AlertDialog…
  components/common/  Price, ProductImage, LoadingBlock, EmptyState, ErrorState, Spinner, LanguageSwitcher
  components/admin/   DataTable, useListParams, PageHeader, FilterBar, FilterSelect, StatusBadge, ConfirmButton, StatCard
  features/<area>/
    api.ts        TanStack Query hooks + query-key factory for that area (the ONLY place that calls api())
    types.ts      request/response types not in api/types.ts
    components/   area components
    pages/        route pages (default export), registered in app/router.tsx
    *.test.ts(x)  tests next to the code
  mocks/          MSW mock backend: db.ts, http.ts helpers, shared*.ts slices, handlers/<area>.ts, seed/*.json (generated)
  lib/            format (formatRM, formatDate, isPostcode, isMyPhone), storage, utils (cn)
```

## Rules

**Data and server state**
- All server data goes through TanStack Query.
- Each area's `api.ts` exports a key factory (`export const cartKeys = { all: ["cart"] as const, … }`) plus `useXxx` query and mutation hooks.
- Components never call `api()` or `fetch` directly.
- Mutations update or invalidate the affected queries (prefer `setQueryData` with the server's response, e.g. the cart).

**Client**
- `api(key, { params, query, body, idempotencyKey })` returns `data`.
- `apiPage` returns `{ items, meta }`.
- `apiBlob` is for CSV/PDF downloads.
- Pass `idempotencyKey: true` on place order, start payment, refunds and wallet changes. For a retry-safe click, keep one key per attempt with `useRef(crypto.randomUUID())`.

**Errors**
- Every failure is an `ApiError`: `.status`, `.code`, `.reason` (OUT_OF_STOCK, PROMO_USED_UP, SLOT_FULL…), `.fields`.
- Mutations toast automatically. Set `meta: { silent: true }` when the form shows the error itself.
- For forms, map `err.fields` to react-hook-form `setError(field, { message })`.

**Forms:** react-hook-form + zod (`@hookform/resolvers/zod`). Validate like the backend: Malaysian postcodes are 5 digits (`isPostcode`), mobiles `01x…` (`isMyPhone`).

**i18n**
- Every visible string goes through `t("English text")`, from `useI18n()`.
- New strings can get zh/ms with `registerStrings({ zh: {...}, ms: {...} })` at the top of a feature module. English is the fallback.
- Product names come translated from the API, which sends `Accept-Language` automatically.

**Money and dates**
- Money: `formatRM(n)` always, never hand-format.
- Dates: `formatDate` / `formatDateTime` (Asia/Kuala_Lumpur).

**UI**
- Mobile-first: the storefront is mostly used on phones. The bottom tab bar covers 64 px, so the layout already pads `main`.
- Use the prototype's look: brand teal (`bg-brand-600`, `text-brand-700`), deals in orange (`text-deal`), and the classes `btn btn-primary|secondary|outline|danger|deal|ghost|link`, `btn-sm|lg|block`, `field / field-label / input / field-error`, `card / card-title / card-sub`, `chip / chip-active`.
- Use shadcn components for Dialog, Sheet, Select, Tabs, DropdownMenu, AlertDialog, Tooltip and Checkbox.
- Accessibility: labels on inputs, `aria-label` on icon buttons, keyboard-operable controls, visible focus.

**Pages**
- Every page handles loading (`LoadingBlock` or skeletons), errors (`ErrorState` with retry), and empty states (`EmptyState`).
- Set `document.title` (e.g. `"Wild Grouper | DailyMarket"`) with a small `useEffect`.

**Admin pages**
- List state lives in the URL with `useListParams()`.
- Tables use `DataTable`, with server-side page, pageSize and sort; sortable columns set `sortKey`.
- Lists come from `apiPage`. Bulk actions go through the `selected` / `bulkActions` props.
- Destructive actions use `ConfirmButton`.
- Gate actions on `useAuth().can("permission")` (permissions: orders, inventory, customers, reports, products, reviews, marketing, content, settings; `*` = all).

**Types:** shared models are in `api/types.ts`. Don't redefine them; extend in `features/<area>/types.ts`.

**No `any`.** Strict TypeScript; `npx tsc -b --noEmit` must pass for your files.

## Mock API (MSW)

The mock behaves like the real backend so the UI works unchanged in live mode:
- same paths (from `api/endpoints.ts`)
- `{ data, meta }` envelopes
- RFC 7807 problems
- auth from the Bearer token
- guest carts via `X-Cart-Id`

Use the helpers in `mocks/http.ts`:

| Purpose | Helpers |
|---|---|
| Define a route | `route(key, resolver)` |
| Responses | `ok`, `created`, `noContent`, `paged(request, items)` |
| Errors | `problem`, `notFound`, `invalid(fields)`, `rule(reason, msg)`, `conflict` |
| Read the request | `body`, `query`, `lang` |
| Auth | `currentUser`, `requireCustomer`, `requireAdmin(request, perm)` |
| Cart | `cartKey(request)` |

Data lives in slices: `defineSlice(name, seed)` in `mocks/db.ts`. Call `persist()` after every change.

Shared slices you may read and write:

| File | Slices and helpers |
|---|---|
| `mocks/shared.ts` | `products` (raw seed records; turn into API shapes with `toSummary`/`toProduct`, which translate by language), `categories`, `optionLibrary`, `reviews`, `users`, `sessions`, `orders` (OrderRecord = Order + customerId), `issueSession`, `publicUser`, `findProduct`, `term` |
| `mocks/shared-commerce.ts` | `carts`, `addresses`, `wallets`, `points`, `loyaltySettings`, `walletBalance`, `pointsBalance`, `coupons`, `promotions`, `TAXABLE_CATEGORIES`, `SST_RATE`, `banners`, `deliveryConfig`, `locations`, `zoneForPostcode` |

Domain-only slices go in your own handler file. Never edit `seed/*.json`; it is regenerated from the prototype by `npm run seed`.

## Ownership (who builds what)

| Area | Pages and components | Mock handlers |
|---|---|---|
| **A: catalogue and content** | `features/catalog/**` (Home, Shop, Search, Product, Deals, `SearchBox`, `CategoryNav`, `ProductCard`), `features/content/**` (Help/FAQ, CMS page, Contact), `features/reviews/**` (product reviews UI), `features/wishlist/**`, `features/account/pages/WishlistPage.tsx` | catalog, content, reviews, wishlist, stock, promotions |
| **B: cart, checkout, payment, delivery** | `features/cart/**` (`CartButton` with count), `features/checkout/**`, `features/payment/**` (iPay88 + mock gateway page), `features/delivery/**` (`LocationButton` + picker, slots), `features/tracking/**` | cart, checkout, payments, delivery, tracking |
| **C: auth and account** | `features/auth/**` (login, OTP, Google/GitHub, forgot/reset, `AccountMenu`), `features/account/**` except WishlistPage (home, profile, addresses, orders + detail, rewards, notifications, claims, privacy, `CookieConsentBanner`) | auth, account, orders, loyalty, notifications, care |
| **D: admin operations** | `features/admin-ops/**` (admin login, dashboard, orders + detail, claims, customers + detail, reports, audit, staff, roles, send notification) | admin-orders, admin-people |
| **E: admin catalogue and settings** | `features/admin-catalog/**` (products list + editor + import + media, categories, options, inventory, promotions, coupons, banners, pages & FAQ, delivery settings, reviews moderation, settings incl. reset mock data) | admin-catalog, admin-marketing, admin-content |

Shared files (`app/`, `api/`, `auth/`, `components/`, `i18n/`, `lib/`, `mocks/db.ts`, `mocks/http.ts`, `mocks/shared*.ts`) belong to the lead. Ask before changing them; small additive changes (a new optional field on a shared type) are fine. Say so in your report.

### Cross-area contracts (implement exactly these exports; others import them)

- **A** `features/catalog/api.ts`: `useCategories()`, `useProduct(slug)`, `useProducts(params)`, `catalogKeys`.
- **A** `features/catalog/components/ProductCard.tsx`: `<ProductCard product={ProductSummary} />`, with add-to-cart (uses B's `useAddToCart`) and the wishlist heart.
- **A** `features/wishlist/api.ts`: `useWishlist()` and `useToggleWishlist()`.
- **B** `features/cart/api.ts`: `useCart()` (Cart), `useAddToCart()` (mutation `{ productId, variantId, qty, cut?, addons? }`) and `cartKeys`.
- **B** `features/delivery/api.ts`: `useShopperLocation()` returns `{ postcode, name, zone } | null`.
- **B** `mocks/handlers/cart.ts`: `export function addLinesToCart(cartId: string, lines: { productId: string; variantId: string; qty: number; cut?: string | null; addons?: string[] }[]): CartRecord`, used by `orders.reorder`.
- **B** `mocks/handlers/cart.ts`: `export function cartView(cart: CartRecord, request: Request): Cart`, which computes the totals.
- **C** `features/account/api.ts`: `useMe()`, `useAddresses()`, `useSaveAddress()`.
- **C** auth pages accept `?next=` and return there after login. Staff logins go to `/admin`.

Until another area lands, import its contract anyway. If the file isn't there yet, add a minimal version of that export yourself, mark it `// TODO(owner)`, and mention it in your report.

## Payments (Malaysia, through iPay88)

Methods (`GET /payment-methods`):
- **FPX online banking** with a bank list: Maybank2u, CIMB Clicks, Public Bank, RHB Now, Hong Leong Connect, AmOnline, Bank Islam, Bank Rakyat, BSN, Affin, Alliance, OCBC, UOB, HSBC, Standard Chartered.
- **Credit / debit card:** Visa, Mastercard, Amex, plus saved cards.
- **e-wallets:** Touch 'n Go eWallet, GrabPay, ShopeePay, Boost.
- **Cash on delivery** with a maximum, RM300.

Flow:
1. `POST /orders` with `Idempotency-Key`.
2. `/payment/:orderId` calls `POST /payments/ipay88` `{ orderId, method, bank? | wallet? | cardId? }`. It returns `{ url, formFields }`, and the page auto-submits a hidden HTML form to iPay88. COD returns `{ status: "cod_due" }` and skips the gateway.
3. iPay88 sends the shopper back to `/payment/return?orderId=…&status=1|0&transId=…&signature=…`.
4. That page calls `PATCH /orders/:id/payment` and shows success (then `/checkout/placed/:orderId`) or failure with "Try again / choose another method".

In mock mode `url` is `/mock-ipay88` (`features/payment/pages/MockGatewayPage.tsx`, no store chrome). It shows an iPay88-style screen (FPX bank login, card form or e-wallet QR) with **Approve** and **Decline** buttons that redirect back to `/payment/return`.

## Tests

- Vitest + Testing Library.
- Unit-test pure logic: totals, delivery calendar, form schemas, status mappers.
- Component-test at least one key flow per area with a mocked hook or MSW `setupServer` from `msw/node`.
- Run `npx vitest run src/features/<area>`.
