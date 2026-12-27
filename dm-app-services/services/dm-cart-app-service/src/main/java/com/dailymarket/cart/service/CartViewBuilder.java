package com.dailymarket.cart.service;

import com.dailymarket.cart.client.CatalogClient;
import com.dailymarket.cart.client.ClientModels.Availability;
import com.dailymarket.cart.client.ClientModels.AvailabilityLine;
import com.dailymarket.cart.client.ClientModels.AutomaticPromotion;
import com.dailymarket.cart.client.ClientModels.Balances;
import com.dailymarket.cart.client.ClientModels.Fee;
import com.dailymarket.cart.client.ClientModels.FeeRequest;
import com.dailymarket.cart.client.ClientModels.ProductSnapshot;
import com.dailymarket.cart.client.ClientModels.Quote;
import com.dailymarket.cart.client.ClientModels.QuoteLine;
import com.dailymarket.cart.client.ClientModels.QuoteRequest;
import com.dailymarket.cart.client.DeliveryClient;
import com.dailymarket.cart.client.InventoryClient;
import com.dailymarket.cart.client.LoyaltyClient;
import com.dailymarket.cart.client.PricingClient;
import com.dailymarket.cart.config.CartProperties;
import com.dailymarket.cart.domain.CartData;
import com.dailymarket.cart.domain.CartLine;
import com.dailymarket.cart.dto.CartDtos.Cart;
import com.dailymarket.cart.dto.CartDtos.CartLineView;
import com.dailymarket.cart.dto.CartDtos.OptionTag;
import com.dailymarket.cart.dto.CartDtos.ProductInfo;
import com.dailymarket.cart.dto.CartDtos.PromotionAmount;
import com.dailymarket.cart.dto.CartDtos.Totals;
import com.dailymarket.cart.service.CatalogMatch.GroupChoice;
import com.dailymarket.cart.service.CatalogMatch.Priced;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Builds the Cart on read: prices are never stored. Catalogue → names/prices/options, inventory → stock, delivery →
 * the chosen method's fee and the free-delivery threshold, pricing → promotions/coupon/SST/total, loyalty →
 * points/wallet. Every dependency is optional: when one is down the cart still renders and {@code warnings} (shown to
 * the shopper as is) says what is missing. Same rules as the storefront contract (frontend mocks/handlers/cart.ts).
 */
@Component
public class CartViewBuilder {

    private static final Logger log = LoggerFactory.getLogger(CartViewBuilder.class);

    public static final String CATALOG_UNAVAILABLE = "We can't load product details right now. Your items are safe.";
    public static final String STOCK_UNKNOWN = "We can't check stock right now. It is checked again at checkout.";
    public static final String SHIPPING_UNKNOWN = "We can't work out delivery right now. It is calculated at checkout.";
    public static final String PRICING_UNAVAILABLE = "We can't calculate prices right now. Your items are safe; totals will be back shortly.";
    public static final String REWARDS_UNAVAILABLE = "Points and wallet credit can't be applied right now.";
    public static final String LINE_GONE = "An item in your cart is no longer sold and was left out.";
    public static final String STANDARD = "standard";

    private static final BigDecimal WEIGHT_HOLD_RATE = new BigDecimal("0.10");

    private final CatalogClient catalog;
    private final InventoryClient inventory;
    private final PricingClient pricing;
    private final DeliveryClient delivery;
    private final LoyaltyClient loyalty;
    private final CartProperties props;

    public CartViewBuilder(CatalogClient catalog, InventoryClient inventory, PricingClient pricing, DeliveryClient delivery,
                           LoyaltyClient loyalty, CartProperties props) {
        this.catalog = catalog;
        this.inventory = inventory;
        this.pricing = pricing;
        this.delivery = delivery;
        this.loyalty = loyalty;
        this.props = props;
    }

    /** Everything computed for one read. {@code balances} is null for guests or when loyalty is down. */
    public record Built(Cart cart, List<Priced> priced, Map<String, Availability> stock, Balances balances) {}

    /** Without a delivery method: shipping is null ("calculated at checkout"). */
    public Built build(CartData data, Long customerId, String postcode) {
        return build(data, customerId, postcode, null);
    }

    /**
     * @param postcode the shopper's area (?postcode=, else the cart's or the customer's saved location)
     * @param method   delivery method id (?method=), or null when none is chosen yet
     */
    public Built build(CartData data, Long customerId, String postcode, String method) {
        List<String> warnings = new ArrayList<>();

        // 1. catalogue
        Set<String> slugs = new LinkedHashSet<>();
        data.lines().forEach(l -> slugs.add(l.product()));
        Map<String, ProductSnapshot> products = new LinkedHashMap<>();
        boolean catalogUp = true;
        if (!slugs.isEmpty()) {
            List<ProductSnapshot> found = attempt(() -> catalog.snapshot(slugs), "catalog");
            if (found == null) {
                catalogUp = false;
                warnings.add(CATALOG_UNAVAILABLE);
            } else {
                found.forEach(p -> products.put(p.slug(), p));
            }
        }
        List<Priced> priced = new ArrayList<>();
        for (CartLine l : data.lines()) {
            Priced p = CatalogMatch.price(l, products.get(l.product()));
            if (!catalogUp) p = new Priced(l, null, null, null, List.of(), null, null, null, null);
            priced.add(p);
        }

        // 2. stock
        Map<String, Availability> stock = new LinkedHashMap<>();
        List<Priced> checkable = priced.stream().filter(p -> p.variant() != null && p.product() != null).toList();
        if (!checkable.isEmpty()) {
            List<AvailabilityLine> req = checkable.stream().map(p -> new AvailabilityLine(p.product().productId(),
                    p.variant().variantId(), p.line().qty(), p.product().weighed() ? p.variant().grams() : null)).toList();
            List<Availability> res = attempt(() -> inventory.availability(req), "inventory");
            if (res == null || res.size() != checkable.size()) {
                warnings.add(STOCK_UNKNOWN);
            } else {
                for (int i = 0; i < checkable.size(); i++) stock.put(checkable.get(i).line().key(), res.get(i));
            }
        }
        if (catalogUp) warnings.addAll(0, stockWarnings(priced, stock));

        // 3. selected, priceable lines
        List<Priced> billable = priced.stream().filter(p -> p.line().selected() && p.priced()).toList();
        BigDecimal subtotal = billable.stream().map(Priced::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        int itemCount = billable.stream().mapToInt(p -> p.line().qty()).sum();
        BigDecimal weightHold = money(billable.stream().filter(p -> p.product().weighed()).map(Priced::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add).multiply(WEIGHT_HOLD_RATE));

        // 4. delivery: the standard method's free-delivery threshold (progress bar) and the chosen method's base fee
        Delivery d = Delivery.NONE;
        if (!data.lines().isEmpty()) {
            String pc = postcode;
            if (pc == null && customerId != null) {
                var loc = attempt(() -> delivery.location(customerId), "delivery");
                if (loc != null && loc.isPresent()) pc = loc.get().postcode();
            }
            d = delivery(customerId, pc, method);
            if (d.failed()) warnings.add(SHIPPING_UNKNOWN);
        }

        // 5. pricing
        Totals totals = null;
        Balances balances = null;
        if (catalogUp) {
            Quote quote = null;
            if (!billable.isEmpty()) {
                Delivery dd = d;
                quote = attempt(() -> pricing.quote(quoteRequest(customerId, data.meta().couponCode(), dd.methodFee(),
                        dd.methodFreeOver(), billable)), "pricing");
                if (quote == null) warnings.add(PRICING_UNAVAILABLE);
                else if (Boolean.FALSE.equals(quote.couponValid()) && quote.couponMessage() != null) warnings.add(quote.couponMessage());
            }

            // 6. rewards (customers)
            RewardsCalculator.Rewards rewards = RewardsCalculator.Rewards.NONE;
            if (customerId != null && (data.meta().points() || data.meta().wallet())) {
                balances = attempt(() -> loyalty.balances(customerId), "loyalty");
                if (balances == null) warnings.add(REWARDS_UNAVAILABLE);
                else if (quote != null) {
                    rewards = RewardsCalculator.compute(balances, data.meta().points(), data.meta().wallet(), itemsNet(quote), quote.total());
                }
            }
            totals = totals(itemCount, subtotal, weightHold, d, quote, rewards, billable.isEmpty());
        }

        List<AutomaticPromotion> promos = data.lines().isEmpty() || !catalogUp ? List.of()
                : orEmpty(attempt(pricing::automaticPromotions, "pricing promotions"));
        List<CartLineView> views = priced.stream().map(p -> lineView(p, stock.get(p.line().key()), promos)).toList();
        Cart cart = Cart.builder()
                .id(data.id()).lines(views).coupon(data.meta().couponCode())
                .substitutionDefault(data.meta().substitutionDefault())
                .usePoints(data.meta().points()).useWallet(data.meta().wallet())
                .totals(totals).warnings(warnings.isEmpty() ? null : List.copyOf(new LinkedHashSet<>(warnings)))
                .updatedAt(data.meta().updatedAt())
                .build();
        return new Built(cart, priced, stock, balances);
    }

    /**
     * Delivery facts for one read. {@code methodFee}: base fee of the chosen method before free-delivery rules (null:
     * none chosen, not offered here, or delivery down); {@code freeOver}: the standard method's threshold.
     */
    record Delivery(BigDecimal methodFee, BigDecimal methodFreeOver, BigDecimal freeOver, boolean failed) {
        static final Delivery NONE = new Delivery(null, null, null, false);
    }

    private Delivery delivery(Long customerId, String postcode, String method) {
        // subtotal null = the method's list fee; pricing applies the free-delivery threshold to the net amount
        Fee standard = attempt(() -> delivery.fee(new FeeRequest(customerId, postcode, STANDARD, null)), "delivery");
        if (method == null || method.isBlank()) {
            return new Delivery(null, null, standard == null ? null : standard.freeOver(), standard == null);
        }
        Fee chosen = STANDARD.equals(method) ? standard
                : attempt(() -> delivery.fee(new FeeRequest(customerId, postcode, method, null)), "delivery");
        boolean failed = chosen == null || standard == null;
        BigDecimal fee = chosen == null ? null : chosen.fee();   // null fee = not offered in this zone
        return new Delivery(fee, chosen == null ? null : chosen.freeOver(), standard == null ? null : standard.freeOver(), failed);
    }

    static QuoteRequest quoteRequest(Long customerId, String coupon, BigDecimal shipping, BigDecimal freeOver, List<Priced> billable) {
        List<QuoteLine> lines = billable.stream().map(p -> new QuoteLine(p.product().productId(), p.product().slug(),
                p.product().categorySlug(), p.variant().variantId(), p.line().qty(), p.unitPrice(), p.optionsExtra(),
                p.lineTotal())).toList();
        return new QuoteRequest(customerId, coupon, shipping, 0, BigDecimal.ZERO, BigDecimal.ZERO, false, lines, freeOver);
    }

    static BigDecimal itemsNet(Quote q) {
        return nz(q.subtotal()).subtract(nz(q.discount())).subtract(nz(q.promoTotal())).max(BigDecimal.ZERO);
    }

    static Totals totals(int itemCount, BigDecimal subtotal, BigDecimal weightHold, Delivery d, Quote q,
                         RewardsCalculator.Rewards rewards, boolean empty) {
        BigDecimal freeOver = d.freeOver();
        if (q == null) {
            // nothing selected, or pricing down: the catalogue subtotal only, no promotions/coupon/SST
            BigDecimal shipping = d.methodFee() == null ? null : empty ? BigDecimal.ZERO : d.methodFee();
            BigDecimal total = subtotal.add(shipping == null ? BigDecimal.ZERO : shipping);
            return Totals.builder().itemCount(itemCount).subtotal(money(subtotal)).discount(money(BigDecimal.ZERO))
                    .promotions(List.of()).promoTotal(money(BigDecimal.ZERO)).shipping(shipping == null ? null : money(shipping))
                    .shippingSaved(money(BigDecimal.ZERO)).sst(money(BigDecimal.ZERO))
                    .pointsAmount(money(BigDecimal.ZERO)).walletAmount(money(BigDecimal.ZERO)).total(money(total))
                    .weightHold(weightHold).pointsToEarn(total.setScale(0, RoundingMode.FLOOR).intValue())
                    .freeOver(freeOver).amountToFreeShipping(toFree(freeOver, subtotal)).currency("MYR")
                    .estimated(empty ? null : true)
                    .build();
        }
        BigDecimal total = q.total().subtract(rewards.pointsAmount()).subtract(rewards.walletAmount()).max(BigDecimal.ZERO);
        BigDecimal net = nz(q.subtotal()).subtract(nz(q.discount()));
        return Totals.builder().itemCount(itemCount).subtotal(q.subtotal()).discount(q.discount())
                .promotions(q.promotions() == null ? List.of()
                        : q.promotions().stream().map(a -> new PromotionAmount(a.id(), a.name(), a.amount())).toList())
                .promoTotal(q.promoTotal()).shipping(d.methodFee() == null ? null : q.shipping())
                .shippingSaved(q.shippingSaved() == null ? money(BigDecimal.ZERO) : q.shippingSaved())
                .sst(q.sst()).taxRate(q.taxRate()).pointsUsed(rewards.pointsUsed()).pointsAmount(rewards.pointsAmount())
                .walletAmount(rewards.walletAmount()).total(money(total)).weightHold(weightHold)
                .pointsToEarn(total.setScale(0, RoundingMode.FLOOR).intValue())
                .freeOver(freeOver).amountToFreeShipping(toFree(freeOver, net)).currency("MYR")
                .couponValid(q.couponValid()).couponMessage(Boolean.FALSE.equals(q.couponValid()) ? q.couponMessage() : null)
                .build();
    }

    /** RM still to spend for free standard delivery (0 when reached or nothing selected). */
    static BigDecimal toFree(BigDecimal freeOver, BigDecimal net) {
        if (freeOver == null) return money(BigDecimal.ZERO);
        return net.signum() > 0 && net.compareTo(freeOver) < 0 ? money(freeOver.subtract(net)) : money(BigDecimal.ZERO);
    }

    /** Stock problems of the lines, as the shopper reads them (prototype). */
    static List<String> stockWarnings(List<Priced> priced, Map<String, Availability> stock) {
        List<String> out = new ArrayList<>();
        for (Priced p : priced) {
            if (p.product() == null || p.variant() == null || p.problem() != null) {
                out.add(LINE_GONE);
                continue;
            }
            Availability a = stock.get(p.line().key());
            if (a == null) continue;
            int units = units(a, p);
            String name = shortName(p.product().name()) + " (" + p.variant().label() + ")";
            if (units <= 0) out.add(name + " is now out of stock.");
            else if (units < p.line().qty()) out.add(name + ": only " + units + " left. Update your cart.");
        }
        return out;
    }

    private static int units(Availability a, Priced p) {
        Integer grams = p.variant() == null ? null : p.variant().grams();
        return "gram".equals(a.unit()) && grams != null && grams > 0 ? a.available() / grams : a.available();
    }

    static String shortName(String name) {
        return name == null ? "" : name.split("\\|")[0].trim();
    }

    private CartLineView lineView(Priced p, Availability a, List<AutomaticPromotion> promos) {
        CartLine l = p.line();
        Integer stockUnits = null;
        boolean available = p.problem() == null;
        String problem = p.problem();
        boolean weighed = p.product() != null && p.product().weighed();
        Integer grams = p.variant() == null ? null : p.variant().grams();
        if (a != null) {
            stockUnits = units(a, p);
            if (!a.inStock()) {
                available = false;
                if (problem == null) problem = stockUnits > 0 ? "LOW_STOCK" : "OUT_OF_STOCK";
            }
        }
        Integer maxQty = stockUnits == null ? props.maxQtyPerLine() : Math.max(0, Math.min(props.maxQtyPerLine(), stockUnits));
        List<OptionTag> options = new ArrayList<>();
        if (p.cut() != null) options.add(tag(p.cut()));
        p.addons().forEach(gc -> options.add(tag(gc)));
        ProductInfo info;
        if (p.product() == null) {
            info = new ProductInfo(l.product(), null, null, null, maxQty, false);
        } else {
            boolean canEdit = (p.product().optionGroups() != null && !p.product().optionGroups().isEmpty())
                    || (p.product().variants() != null && p.product().variants().size() > 1);
            info = new ProductInfo(p.product().slug(), p.product().name(), p.product().image(),
                    p.variant() == null ? null : p.variant().label(), maxQty, canEdit);
        }
        return CartLineView.builder()
                .key(l.key()).productId(l.product()).variantId(l.variant())
                .cut(p.cut() == null ? l.cut() : p.cut().choice().label())
                .addons(p.addons().isEmpty() ? l.addonList() : p.addons().stream().map(GroupChoice::choice).map(c -> c.label()).toList())
                .qty(l.qty()).selected(l.selected())
                .unitPrice(p.unitPrice()).optionsExtra(p.optionsExtra()).lineTotal(p.lineTotal())
                .soldByWeight(weighed).estGrams(weighed && grams != null ? grams * l.qty() : null)
                .substitution(l.substitution()).promotion(promotionFor(promos, p)).stock(stockUnits)
                .options(options).available(available).problem(problem)
                .product(info)
                .build();
    }

    private static OptionTag tag(GroupChoice gc) {
        return new OptionTag(gc.choice().label(), gc.group().label(), gc.choice().price() == null ? BigDecimal.ZERO : gc.choice().price());
    }

    /** Name of the first running promotion for the line's product or category (the line's badge). */
    static String promotionFor(List<AutomaticPromotion> promos, Priced p) {
        if (p.product() == null) return null;
        for (AutomaticPromotion pr : promos) {
            boolean byProduct = pr.productIds() != null && pr.productIds().contains(p.product().slug());
            boolean byCategory = p.product().categorySlug() != null && (p.product().categorySlug().equals(pr.category())
                    || (pr.categories() != null && pr.categories().contains(p.product().categorySlug())));
            if (byProduct || byCategory) return pr.name();
        }
        return null;
    }

    /** Read-path call: null when the dependency fails (circuit open, timeout, 5xx…). */
    private <T> T attempt(Supplier<T> call, String dependency) {
        try {
            return call.get();
        } catch (RuntimeException e) {
            log.warn("{} unavailable while building a cart: {}", dependency, e.toString());
            return null;
        }
    }

    private static <T> List<T> orEmpty(List<T> l) {
        return l == null ? List.of() : l;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
