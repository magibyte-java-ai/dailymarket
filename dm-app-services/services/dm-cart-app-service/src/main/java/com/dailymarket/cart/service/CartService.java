package com.dailymarket.cart.service;

import com.dailymarket.cart.client.CatalogClient;
import com.dailymarket.cart.client.ClientModels.Availability;
import com.dailymarket.cart.client.ClientModels.AvailabilityLine;
import com.dailymarket.cart.client.ClientModels.Balances;
import com.dailymarket.cart.client.ClientModels.CouponValidateRequest;
import com.dailymarket.cart.client.ClientModels.CouponValidation;
import com.dailymarket.cart.client.ClientModels.ProductSnapshot;
import com.dailymarket.cart.client.InventoryClient;
import com.dailymarket.cart.client.LoyaltyClient;
import com.dailymarket.cart.client.PricingClient;
import com.dailymarket.cart.config.CartProperties;
import com.dailymarket.cart.domain.CartData;
import com.dailymarket.cart.domain.CartLine;
import com.dailymarket.cart.domain.CartMeta;
import com.dailymarket.cart.dto.CartDtos.AddItemRequest;
import com.dailymarket.cart.dto.CartDtos.ApplyPromoResult;
import com.dailymarket.cart.dto.CartDtos.Cart;
import com.dailymarket.cart.dto.CartDtos.InternalCart;
import com.dailymarket.cart.dto.CartDtos.InternalLine;
import com.dailymarket.cart.dto.CartDtos.InternalMeta;
import com.dailymarket.cart.dto.CartDtos.LineOption;
import com.dailymarket.cart.dto.CartDtos.PointsInfo;
import com.dailymarket.cart.dto.CartDtos.PromoView;
import com.dailymarket.cart.dto.CartDtos.RewardsResult;
import com.dailymarket.cart.dto.CartDtos.SelectRequest;
import com.dailymarket.cart.dto.CartDtos.SubDefaultResult;
import com.dailymarket.cart.dto.CartDtos.UpdateItemRequest;
import com.dailymarket.cart.dto.CartDtos.WalletInfo;
import com.dailymarket.cart.repository.CartStore;
import com.dailymarket.cart.service.CatalogMatch.Chosen;
import com.dailymarket.cart.service.CatalogMatch.Priced;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import com.dailymarket.platform.events.OrderEvents.OrderCreatedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderLine;
import com.dailymarket.platform.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Cart operations. Guests: cart id from X-Cart-Id ("g-…"); customers: "c-&lt;customerId&gt;". Every operation returns
 * the cart priced for the shopper's {@link View} (postcode + delivery method from the query string), like the
 * storefront contract (frontend mocks/handlers/cart.ts).
 */
@Service
public class CartService {

    private static final Logger log = LoggerFactory.getLogger(CartService.class);
    private static final Pattern GUEST_ID = Pattern.compile("^g-[A-Za-z0-9]{16,40}$");
    private static final Pattern POSTCODE = Pattern.compile("^\\d{5}$");
    private static final Pattern METHOD = Pattern.compile("^[a-z0-9-]{1,30}$");

    /** How to price the returned cart: ?postcode= and ?method= (null = no method chosen: shipping null). */
    public record View(String postcode, String method) {
        public static final View NONE = new View(null, null);

        public static View of(String postcode, String method) {
            return new View(postcode != null && POSTCODE.matcher(postcode).matches() ? postcode : null,
                    method != null && METHOD.matcher(method).matches() ? method : null);
        }
    }

    private final CartStore store;
    private final CartViewBuilder views;
    private final CatalogClient catalog;
    private final InventoryClient inventory;
    private final PricingClient pricing;
    private final LoyaltyClient loyalty;
    private final CartProperties props;

    public CartService(CartStore store, CartViewBuilder views, CatalogClient catalog, InventoryClient inventory,
                       PricingClient pricing, LoyaltyClient loyalty, CartProperties props) {
        this.store = store;
        this.views = views;
        this.catalog = catalog;
        this.inventory = inventory;
        this.pricing = pricing;
        this.loyalty = loyalty;
        this.props = props;
    }

    // ------------------------------------------------------------------ cart identity

    public static boolean isGuestId(String id) {
        return id != null && GUEST_ID.matcher(id).matches();
    }

    public static String customerCartId(long customerId) {
        return "c-" + customerId;
    }

    static String newGuestId() {
        return "g-" + UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * The caller's cart. A customer who also sends a guest X-Cart-Id gets that guest cart merged into theirs once
     * (see {@link CartStore#mergeInto}) and the guest cart deleted. A guest without a (valid) X-Cart-Id gets a new id.
     */
    public String resolve(CurrentUser user, String headerCartId) {
        if (user.isAuthenticated() && user.isCustomer()) {
            String mine = customerCartId(user.userId());
            if (isGuestId(headerCartId)) {
                int merged = store.mergeInto(headerCartId, mine, user.userId(), props.maxQtyPerLine());
                if (merged > 0) log.info("Merged {} line(s) of guest cart {} into {}", merged, headerCartId, mine);
            }
            return mine;
        }
        return isGuestId(headerCartId) ? headerCartId : newGuestId();
    }

    private static Long customerOf(String cartId, CartMeta meta) {
        if (meta.customerId() != null) return meta.customerId();
        if (cartId.startsWith("c-")) {
            try {
                return Long.parseLong(cartId.substring(2));
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ reads

    public Cart get(String cartId, String postcode) {
        return get(cartId, View.of(postcode, null));
    }

    public Cart get(String cartId, View view) {
        CartData data = store.load(cartId);
        View v = view == null ? View.NONE : view;
        return views.build(data, customerOf(cartId, data.meta()), v.postcode() != null ? v.postcode() : data.meta().postcode(),
                v.method()).cart();
    }

    /** GET /internal/carts/{cartId}: the Cart plus customerId, selected lines with ids/sku, and meta. */
    public InternalCart internal(String cartId) {
        if (!isGuestId(cartId) && !cartId.matches("^c-\\d+$")) throw ApiException.notFound("cart", cartId);
        CartData data = store.load(cartId);
        if (!data.exists()) throw ApiException.notFound("cart", cartId);
        Long customerId = customerOf(cartId, data.meta());
        CartViewBuilder.Built built = views.build(data, customerId, data.meta().postcode(), null);
        List<InternalLine> selected = new ArrayList<>();
        for (Priced p : built.priced()) {
            if (!p.line().selected()) continue;
            Availability a = built.stock().get(p.line().key());
            List<LineOption> options = new ArrayList<>();
            if (p.cut() != null) options.add(new LineOption(p.cut().group().label(), p.cut().choice().label(), p.cut().choice().price()));
            p.addons().forEach(gc -> options.add(new LineOption(gc.group().label(), gc.choice().label(), gc.choice().price())));
            boolean weighed = p.product() != null && p.product().weighed();
            Integer grams = p.variant() == null ? null : p.variant().grams();
            selected.add(InternalLine.builder()
                    .key(p.line().key())
                    .productId(p.product() != null ? p.product().productId() : p.line().productRef())
                    .productSlug(p.line().product())
                    .variantId(p.variant() != null ? p.variant().variantId() : p.line().variantRef())
                    .variantCode(p.line().variant())
                    .sku(p.variant() == null ? null : p.variant().sku())
                    .name(p.product() == null ? null : p.product().name())
                    .categorySlug(p.product() == null ? null : p.product().categorySlug())
                    .qty(p.line().qty()).cut(p.line().cut()).addons(p.line().addonList()).options(options)
                    .unitPrice(p.unitPrice()).optionsPrice(p.optionsExtra()).lineTotal(p.lineTotal())
                    .soldByWeight(weighed).estGrams(weighed && grams != null ? grams * p.line().qty() : null)
                    .substitution(p.line().substitution())
                    .available(p.problem() == null && (a == null || a.inStock()))
                    .build());
        }
        Cart c = built.cart();
        return new InternalCart(c.id(), customerId, c.lines(), c.coupon(), c.totals(), c.warnings(), c.updatedAt(), selected,
                new InternalMeta(data.meta().couponCode(), data.meta().points(), data.meta().wallet(), data.meta().substitutionDefault()));
    }

    // ------------------------------------------------------------------ line changes

    public Cart addItem(String cartId, Long customerId, AddItemRequest req) {
        return addItem(cartId, customerId, req, View.NONE);
    }

    /**
     * Same choices → one line, quantities add up, capped at min(stock, max per line). 422 OUT_OF_STOCK when nothing is
     * left; 422 MAX_QTY when the line is already at the maximum.
     */
    public Cart addItem(String cartId, Long customerId, AddItemRequest req, View view) {
        CartData data = store.load(cartId);
        ProductSnapshot p = product(req.productId());
        Chosen chosen = CatalogMatch.choose(p, req.variantId(), req.cut(), req.addons());
        String key = CartLine.key(p.slug(), chosen.variant().code(), chosen.cut(), chosen.addons());
        CartLine existing = data.line(key);
        if (existing == null && data.lines().size() >= props.maxLines()) {
            throw ApiException.businessRule("CART_FULL", "Your cart can hold up to " + props.maxLines() + " different items.");
        }
        int max = maxFor(p, chosen);
        if (max <= 0) throw ApiException.businessRule("OUT_OF_STOCK", "Sorry, out of stock.");
        int already = existing == null ? 0 : existing.qty();
        if (already >= max) throw ApiException.businessRule("MAX_QTY", "You already have the maximum (" + max + ") of this item.");
        int qty = Math.min(already + Math.max(1, req.qty()), max);
        CartLine line = existing != null ? existing.withQty(qty).withSelected(true)
                : new CartLine(p.slug(), p.productId(), chosen.variant().code(), chosen.variant().variantId(), chosen.cut(),
                        CartLine.joinAddons(chosen.addons()), qty, true, data.meta().substitutionDefault(), Instant.now());
        store.saveLine(cartId, line);
        ensureMeta(cartId, data, customerId);
        return get(cartId, view);
    }

    public Cart updateItem(String cartId, String key, UpdateItemRequest req) {
        return updateItem(cartId, key, req, View.NONE);
    }

    /**
     * Quantity (0 removes the line, capped at stock and the per-line maximum) and/or size, cut and add-ons (the
     * product page's ?edit= flow). When the size or add-ons are sent, a null cut means "no cut". A line whose new
     * choices match another line is merged into it.
     */
    public Cart updateItem(String cartId, String key, UpdateItemRequest req, View view) {
        CartData data = store.load(cartId);
        CartLine line = requireLine(data, key);
        if (req.qty() != null && req.qty() < 1) {
            store.removeLines(cartId, List.of(key));
            return get(cartId, view);
        }
        boolean optionsChange = req.variantId() != null || req.cut() != null || req.addons() != null;
        int qty = req.qty() != null ? req.qty() : line.qty();
        ProductSnapshot p = product(line.product());
        String cut = req.cut() != null ? (req.cut().isBlank() ? null : req.cut())
                : (req.variantId() != null || req.addons() != null) ? null : line.cut();
        Chosen chosen = CatalogMatch.choose(p, req.variantId() != null ? req.variantId() : line.variant(), cut,
                req.addons() != null ? req.addons() : line.addonList());
        String newKey = CartLine.key(p.slug(), chosen.variant().code(), chosen.cut(), chosen.addons());
        CartLine target = newKey.equals(key) ? null : data.line(newKey);
        int max = maxFor(p, chosen);
        if (max <= 0) throw ApiException.businessRule("OUT_OF_STOCK", "Sorry, out of stock.");
        int finalQty = Math.min(max, target == null ? qty : target.qty() + qty);
        CartLine updated = target != null ? target.withQty(finalQty).withSelected(true)
                : optionsChange
                ? new CartLine(p.slug(), p.productId(), chosen.variant().code(), chosen.variant().variantId(), chosen.cut(),
                        CartLine.joinAddons(chosen.addons()), finalQty, line.selected(), line.substitution(), line.addedAt())
                : line.withQty(finalQty);
        if (!newKey.equals(key)) store.removeLines(cartId, List.of(key));
        store.saveLine(cartId, updated);
        return get(cartId, view);
    }

    public Cart removeItem(String cartId, String key) {
        return removeItem(cartId, key, View.NONE);
    }

    public Cart removeItem(String cartId, String key, View view) {
        CartData data = store.load(cartId);
        if (data.line(key) != null) store.removeLines(cartId, List.of(key));
        return get(cartId, view);
    }

    public Cart select(String cartId, SelectRequest req) {
        return select(cartId, req, View.NONE);
    }

    public Cart select(String cartId, SelectRequest req, View view) {
        CartData data = store.load(cartId);
        boolean selected = req.selected() == null || req.selected();
        Set<String> keys = Boolean.TRUE.equals(req.all()) ? null : new HashSet<>(req.keys() == null ? List.of() : req.keys());
        for (CartLine l : data.lines()) {
            if ((keys == null || keys.contains(l.key())) && l.selected() != selected) store.saveLine(cartId, l.withSelected(selected));
        }
        return get(cartId, view);
    }

    /** Removes the lines and the coupon; the substitution default and rewards choices stay. */
    public Cart clear(String cartId) {
        return clear(cartId, View.NONE);
    }

    public Cart clear(String cartId, View view) {
        CartData data = store.load(cartId);
        store.delete(cartId);
        if (data.exists() && data.meta() != CartMeta.EMPTY) store.saveMeta(cartId, data.meta().withCoupon(null));
        return get(cartId, view);
    }

    public Cart substitution(String cartId, String key, String substitution) {
        return substitution(cartId, key, substitution, View.NONE);
    }

    public Cart substitution(String cartId, String key, String substitution, View view) {
        CartData data = store.load(cartId);
        store.saveLine(cartId, requireLine(data, key).withSubstitution(substitution));
        return get(cartId, view);
    }

    public SubDefaultResult substitutionDefault(String cartId, Long customerId, String substitution) {
        return substitutionDefault(cartId, customerId, substitution, View.NONE);
    }

    /** New default; lines still on the old default follow it (prototype). Returns the default and the cart. */
    public SubDefaultResult substitutionDefault(String cartId, Long customerId, String substitution, View view) {
        CartData data = store.load(cartId);
        String old = data.meta().substitutionDefault();
        for (CartLine l : data.lines()) {
            if (old.equals(l.substitution() == null ? old : l.substitution()) && !substitution.equals(l.substitution())) {
                store.saveLine(cartId, l.withSubstitution(substitution));
            }
        }
        CartMeta meta = baseMeta(data, customerId).withSubDefault(substitution);
        store.saveMeta(cartId, meta);
        return new SubDefaultResult(meta.substitutionDefault(), get(cartId, view));
    }

    // ------------------------------------------------------------------ promo code

    public ApplyPromoResult applyPromo(String cartId, Long customerId, String code) {
        return applyPromo(cartId, customerId, code, View.NONE);
    }

    /** Errors: 404 PROMO_NOT_FOUND, 422 PROMO_EXPIRED / PROMO_USED_UP / PROMO_MIN_SPEND / PROMO_INACTIVE / PROMO_NOT_STARTED. */
    public ApplyPromoResult applyPromo(String cartId, Long customerId, String code, View view) {
        CartData data = store.load(cartId);
        Cart before = views.build(data, customerOf(cartId, data.meta()), data.meta().postcode()).cart();
        BigDecimal subtotal = before.totals() == null ? BigDecimal.ZERO : before.totals().subtotal();
        CouponValidation v;
        try {
            v = pricing.validateCoupon(new CouponValidateRequest(code.trim().toUpperCase(), customerId, subtotal));
        } catch (ApiException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("pricing unavailable for promo {}: {}", code, e.toString());
            throw ApiException.unavailable("Promo codes");
        }
        if (v == null) throw ApiException.unavailable("Promo codes");
        if (!v.valid()) throw promoError(v);
        store.saveMeta(cartId, baseMeta(data, customerId).withCoupon(v.code()));
        Cart cart = get(cartId, view);
        PromoView promo = promoView(v);
        String title = v.title() != null ? v.title() : v.label() != null ? v.label() : v.code();
        int used = v.used() == null ? 0 : v.used();
        String message = title + " applied. Use " + (used + 1) + " of " + (v.maxUses() == null ? 1 : v.maxUses()) + ".";
        return new ApplyPromoResult(cart, promo, message);
    }

    static PromoView promoView(CouponValidation v) {
        String type = "freeship".equals(v.type()) ? "shipping" : v.type();
        String state = v.remaining() != null && v.remaining() == 0 ? "used" : "active";
        return new PromoView(v.code(), v.title() != null ? v.title() : v.label(), v.label(), type, v.value(), v.min(), v.maxUses(),
                v.used(), v.remaining(), v.expiresAt(), state);
    }

    /** pricing reasons → API errors (frontend promos.apply). */
    static ApiException promoError(CouponValidation v) {
        String reason = v.reason() == null ? "PROMO_INVALID" : v.reason();
        String message = v.message() == null ? "That promo code can't be used." : v.message();
        return switch (reason) {
            case "PROMO_NOT_FOUND" -> new ApiException(ErrorCode.NOT_FOUND, "PROMO_NOT_FOUND", message);
            case "MIN_SPEND", "PROMO_MIN_SPEND" -> ApiException.businessRule("PROMO_MIN_SPEND", message);
            case "LOGIN_REQUIRED" -> ApiException.unauthenticated(message);
            default -> ApiException.businessRule(reason, message);
        };
    }

    public Cart removePromo(String cartId, Long customerId) {
        return removePromo(cartId, customerId, View.NONE);
    }

    public Cart removePromo(String cartId, Long customerId, View view) {
        CartData data = store.load(cartId);
        if (data.meta().couponCode() != null) store.saveMeta(cartId, baseMeta(data, customerId).withCoupon(null));
        return get(cartId, view);
    }

    // ------------------------------------------------------------------ rewards (customer only)

    public RewardsResult applyRewards(long customerId, Boolean usePoints, Boolean useWallet) {
        return applyRewards(customerId, usePoints, useWallet, View.NONE);
    }

    /**
     * checkout.applyRewards: 422 POINTS_TOO_FEW below the minimum (500 by default); the wallet is only used when it
     * has a balance. Returns totals, points {balance, usable, value, min}, wallet {balance} and the cart.
     */
    public RewardsResult applyRewards(long customerId, Boolean usePoints, Boolean useWallet, View view) {
        String cartId = customerCartId(customerId);
        CartData data = store.load(cartId);
        Balances balances;
        try {
            balances = loyalty.balances(customerId);
        } catch (RuntimeException e) {
            log.warn("loyalty unavailable for rewards: {}", e.toString());
            throw ApiException.unavailable("Points and wallet");
        }
        if (Boolean.TRUE.equals(usePoints) && RewardsCalculator.usablePoints(balances) == 0) {
            throw ApiException.businessRule("POINTS_TOO_FEW", "You can use points from " + RewardsCalculator.minPoints(balances) + ".");
        }
        boolean points = usePoints != null ? usePoints : data.meta().points();
        boolean walletHasMoney = balances != null && balances.walletBalance() != null && balances.walletBalance().signum() > 0;
        boolean wallet = useWallet != null ? useWallet && walletHasMoney : data.meta().wallet();
        store.saveMeta(cartId, baseMeta(data, customerId).withRewards(points, wallet));
        Cart cart = get(cartId, view);
        return new RewardsResult(cart.totals(),
                new PointsInfo(balances == null ? null : balances.pointsAvailable(), RewardsCalculator.usableWholeRinggit(balances),
                        balances == null ? null : balances.pointValue(), RewardsCalculator.minPoints(balances)),
                new WalletInfo(balances == null ? null : balances.walletBalance()), cart);
    }

    // ------------------------------------------------------------------ order placed

    /** Removes the ordered (selected) lines and the coupon. Idempotent per event id (SET NX). */
    public void orderPlaced(String eventId, OrderCreatedEvent e) {
        if (e.cartId() == null || e.cartId().isBlank()) return;
        if (!store.markProcessed(eventId)) return;
        try {
            CartData data = store.load(e.cartId());
            if (!data.exists()) return;
            Set<String> slugs = new HashSet<>();
            Set<Long> ids = new HashSet<>();
            for (OrderLine l : e.items() == null ? List.<OrderLine>of() : e.items()) {
                if (l.productSlug() != null) slugs.add(l.productSlug());
                if (l.productId() != null) ids.add(l.productId());
            }
            List<String> remove = data.lines().stream()
                    .filter(CartLine::selected)
                    .filter(l -> slugs.contains(l.product()) || (l.productRef() != null && ids.contains(l.productRef())))
                    .map(CartLine::key).toList();
            store.removeLines(e.cartId(), remove);
            if (data.meta().couponCode() != null) store.saveMeta(e.cartId(), data.meta().withCoupon(null));
            log.info("Order {}: removed {} line(s) from cart {}", e.orderNumber(), remove.size(), e.cartId());
        } catch (RuntimeException ex) {
            store.unmarkProcessed(eventId);   // let the retry run again
            throw ex;
        }
    }

    // ------------------------------------------------------------------ helpers

    private ProductSnapshot product(String slug) {
        List<ProductSnapshot> found;
        try {
            found = catalog.snapshot(List.of(slug));
        } catch (ApiException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("catalog unavailable: {}", e.toString());
            throw ApiException.unavailable("The product catalogue");
        }
        ProductSnapshot p = found.stream().filter(s -> slug.equals(s.slug())).findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "PRODUCT_NOT_FOUND", "That product is no longer available."));
        if (!p.isActive()) throw ApiException.businessRule("PRODUCT_UNAVAILABLE", "That product is no longer available.");
        return p;
    }

    /**
     * Largest quantity a line can have (prototype maxQtyFor): stock in units of the chosen size, capped at the per-line
     * maximum. Unknown stock (inventory down) allows the maximum; stock is checked again at checkout.
     */
    int maxFor(ProductSnapshot p, Chosen chosen) {
        int cap = props.maxQtyPerLine();
        List<Availability> res;
        try {
            Integer grams = p.weighed() ? chosen.variant().grams() : null;
            res = inventory.availability(List.of(new AvailabilityLine(p.productId(), chosen.variant().variantId(), 1, grams)));
        } catch (RuntimeException e) {
            log.warn("inventory unavailable, allowing up to {} × {} (stock re-checked at checkout): {}", cap, p.slug(), e.toString());
            return cap;
        }
        if (res == null || res.isEmpty()) return cap;
        Availability a = res.get(0);
        Integer g = chosen.variant().grams();
        int units = "gram".equals(a.unit()) && g != null && g > 0 ? a.available() / g : a.available();
        return Math.max(0, Math.min(cap, units));
    }

    private static CartLine requireLine(CartData data, String key) {
        CartLine line = data.line(key);
        if (line == null) throw new ApiException(ErrorCode.NOT_FOUND, "NOT_FOUND", "That item is no longer in your cart.");
        return line;
    }

    private static CartMeta baseMeta(CartData data, Long customerId) {
        CartMeta m = data.meta();
        return customerId != null && m.customerId() == null ? m.withCustomer(customerId) : m;
    }

    private void ensureMeta(String cartId, CartData data, Long customerId) {
        if (!data.exists() || data.meta() == CartMeta.EMPTY || (customerId != null && data.meta().customerId() == null)) {
            store.saveMeta(cartId, baseMeta(data, customerId).withCustomer(customerId));
        }
    }
}
