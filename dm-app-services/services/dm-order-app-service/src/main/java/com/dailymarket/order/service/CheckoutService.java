package com.dailymarket.order.service;

import com.dailymarket.order.client.CartClient;
import com.dailymarket.order.client.CartClient.CartLine;
import com.dailymarket.order.client.CartClient.CartSnapshot;
import com.dailymarket.order.client.CatalogClient;
import com.dailymarket.order.client.CatalogClient.Choice;
import com.dailymarket.order.client.CatalogClient.OptionGroup;
import com.dailymarket.order.client.CatalogClient.ProductSnapshot;
import com.dailymarket.order.client.CatalogClient.Variant;
import com.dailymarket.order.client.CustomerClient;
import com.dailymarket.order.client.DeliveryClient;
import com.dailymarket.order.client.DeliveryClient.FeeRequest;
import com.dailymarket.order.client.DeliveryClient.FeeResponse;
import com.dailymarket.order.client.InventoryClient;
import com.dailymarket.order.client.InventoryClient.Availability;
import com.dailymarket.order.client.InventoryClient.AvailabilityRequest;
import com.dailymarket.order.client.LoyaltyClient;
import com.dailymarket.order.client.LoyaltyClient.Balances;
import com.dailymarket.order.client.PaymentClient;
import com.dailymarket.order.client.PricingClient;
import com.dailymarket.order.client.PricingClient.QuoteLine;
import com.dailymarket.order.client.PricingClient.QuoteRequest;
import com.dailymarket.order.client.PricingClient.QuoteResponse;
import com.dailymarket.order.config.OrderProperties;
import com.dailymarket.order.domain.Order;
import com.dailymarket.order.domain.PaymentMethod;
import com.dailymarket.order.domain.PaymentStatus;
import com.dailymarket.order.dto.CheckoutDtos.AddressInput;
import com.dailymarket.order.dto.CheckoutDtos.FulfilmentInput;
import com.dailymarket.order.dto.CheckoutDtos.PaymentInput;
import com.dailymarket.order.dto.CheckoutDtos.PaymentNext;
import com.dailymarket.order.dto.CheckoutDtos.PlaceOrderRequest;
import com.dailymarket.order.dto.CheckoutDtos.PlaceOrderResponse;
import com.dailymarket.order.dto.CheckoutDtos.ValidateCheckoutRequest;
import com.dailymarket.order.dto.CheckoutDtos.ValidateCheckoutResponse;
import com.dailymarket.order.dto.OrderDtos.AddressView;
import com.dailymarket.order.dto.OrderDtos.FulfilmentView;
import com.dailymarket.order.dto.OrderDtos.OrderView;
import com.dailymarket.order.dto.OrderDtos.PromotionView;
import com.dailymarket.order.dto.OrderDtos.StoreView;
import com.dailymarket.order.dto.OrderDtos.TotalsView;
import com.dailymarket.order.dto.OrderDtos.ZoneView;
import com.dailymarket.order.repository.OrderRepository;
import com.dailymarket.order.service.TotalsCalculator.Breakdown;
import com.dailymarket.order.service.TotalsCalculator.PointsRedemption;
import com.dailymarket.order.service.TotalsCalculator.WeighedLine;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import com.dailymarket.platform.security.CurrentUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * checkout.validate and orders.create (dm-app-web/src/features/checkout, mocks checkout.ts). Placing an order is the
 * first step of the event-orchestrated saga:
 * <ol>
 *   <li>the form's fields (contact, address or pick-up) → 400 with the form's field keys;</li>
 *   <li>dm-cart-app-service: the selected lines; dm-catalog-app-service: current product snapshots;</li>
 *   <li>dm-delivery-app-service: zone, fee, date / slot availability ("{Method} is not available for {postcode}.");</li>
 *   <li>dm-loyalty-app-service balances when points or wallet are used; dm-pricing-app-service: the quote (the only source of totals);</li>
 *   <li>placing only: inventory availability (every short line listed), {@code expectedTotal}, the payment choice;</li>
 *   <li>one transaction: order + lines + fulfilment + discounts + saga + history + ORDER_PLACED outbox row.</li>
 * </ol>
 * Online payments are started by the storefront ({@code next: "pay"} → payments.start); cash on delivery is
 * recorded with dm-payment-app-service right away.
 */
@Service
public class CheckoutService {

    static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");

    private final CartClient cart;
    private final CatalogClient catalog;
    private final DeliveryClient delivery;
    private final LoyaltyClient loyalty;
    private final PricingClient pricing;
    private final InventoryClient inventory;
    private final PaymentClient payments;
    private final CustomerClient customers;
    private final OrderRepository orders;
    private final OrderPlacementWriter writer;
    private final OrderViewAssembler views;
    private final PiiCipher cipher;
    private final OrderProperties props;
    private final Clock clock;

    public CheckoutService(CartClient cart, CatalogClient catalog, DeliveryClient delivery, LoyaltyClient loyalty,
                           PricingClient pricing, InventoryClient inventory, PaymentClient payments, CustomerClient customers,
                           OrderRepository orders, OrderPlacementWriter writer, OrderViewAssembler views, PiiCipher cipher,
                           OrderProperties props, Clock clock) {
        this.cart = cart;
        this.catalog = catalog;
        this.delivery = delivery;
        this.loyalty = loyalty;
        this.pricing = pricing;
        this.inventory = inventory;
        this.payments = payments;
        this.customers = customers;
        this.orders = orders;
        this.writer = writer;
        this.views = views;
        this.cipher = cipher;
        this.props = props;
        this.clock = clock;
    }

    /** One option chosen on a line, as bought. */
    public record ChosenOption(String groupCode, String choiceCode, String name, BigDecimal price) {}

    public record PricedLine(CartLine cartLine, ProductSnapshot product, Variant variant, List<ChosenOption> options,
                             int quantity, BigDecimal unitPrice, BigDecimal optionsPrice, BigDecimal lineTotal,
                             Integer estimatedGrams) {}

    /** Where and when, as checked with dm-delivery-app-service. {@code date} / {@code slot} are null when not booked. */
    public record ResolvedFulfilment(String type, String method, LocalDate date, String slot, AddressInput address,
                                     String addressId, String storeId, StoreView store, List<String> handling,
                                     String notes, String zoneId, String zoneName) {
        public boolean pickup() {
            return "pickup".equals(type);
        }
    }

    /** The payment method and its detail (bank name, e-wallet code, "Visa •••• 4242" / "new"). */
    public record PaymentChoice(PaymentMethod method, String provider) {}

    /** Everything needed to write the order. */
    public record Priced(String cartId, CartSnapshot cart, List<PricedLine> lines, FeeResponse fee, QuoteResponse quote,
                         Breakdown totals, BigDecimal weightHold, int pointsToEarn, ResolvedFulfilment fulfilment) {}

    // ------------------------------------------------------------------ checkout.validate

    public ValidateCheckoutResponse validate(ValidateCheckoutRequest r, CurrentUser user, String cartIdHeader) {
        requireShopper(user);
        Priced p = price(r, user, cartIdHeader, false, false);
        return new ValidateCheckoutResponse(true, p.cart(), fulfilmentView(p.fulfilment(), r.note()), totalsView(p), List.of());
    }

    // ------------------------------------------------------------------ orders.create

    public PlaceOrderResponse place(PlaceOrderRequest r, CurrentUser user, String cartIdHeader, String idempotencyHeader) {
        String key = firstNonBlank(idempotencyHeader, r.idempotencyKey());
        if (key != null) {
            Optional<Order> existing = orders.findByIdempotencyKey(key);
            if (existing.isPresent()) {
                Order o = existing.get();
                if (!Objects.equals(o.getCustomerId(), user.userId())) {
                    throw ApiException.conflict("IDEMPOTENCY_KEY_REUSED", "This idempotency key was already used");
                }
                return placed(views.view(o, false));
            }
        }
        requireShopper(user);
        if (user.isAuthenticated() && customers.customer(user.userId()).map(CustomerClient.Customer::blocked).orElse(false)) {
            throw new ApiException(ErrorCode.FORBIDDEN, "CUSTOMER_BLOCKED", "Ordering is paused on this account. Please contact us.");
        }
        if (r.consent() == null || !Boolean.TRUE.equals(r.consent().pdpa())) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "CONSENT_REQUIRED",
                    "Please agree to the Terms and Privacy policy to place your order.",
                    Map.of("consent.pdpa", "Please agree to continue."));
        }
        Map<String, String> einvoice = CheckoutValidator.einvoice(r.einvoice());
        if (!einvoice.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "EINVOICE_INVALID", einvoice.values().iterator().next(), einvoice);
        }
        if (r.einvoice() != null && !cipher.enabled()) throw ApiException.unavailable("e-Invoice");

        Priced p = price(r.asValidation(), user, cartIdHeader, true, true);
        BigDecimal total = p.totals().total();
        if (r.expectedTotal() != null && r.expectedTotal().subtract(total).abs().compareTo(new BigDecimal("0.009")) > 0) {
            throw ApiException.businessRule("PRICE_CHANGED", "Prices changed since you reviewed your order. The new total is RM"
                    + total.setScale(2, RoundingMode.HALF_UP) + ".");
        }
        PaymentChoice choice = paymentChoice(r.payment(), total, p.fulfilment(), user);
        Order order = writer.write(r, user, p, key, choice);

        if (order.getPaymentStatus() == PaymentStatus.COD_DUE) {
            Map<String, Object> start = new LinkedHashMap<>();
            start.put("orderId", order.getOrderNumber());
            start.put("method", "cod");
            payments.start(start);   // best effort: dm-payment-app-service also accepts the COD start later
        }
        return placed(views.view(order, false));
    }

    static PlaceOrderResponse placed(OrderView view) {
        String status = view.payment() == null ? "unpaid" : view.payment().status();
        boolean pay = Set.of("unpaid", "pending", "failed").contains(status);
        return new PlaceOrderResponse(view, pay ? "pay" : "done", new PaymentNext(pay ? "redirect" : "none"));
    }

    /** The payment method as chosen at checkout (mocks checkout.ts: FPX bank, e-wallet, saved card, COD limit). */
    PaymentChoice paymentChoice(PaymentInput pay, BigDecimal total, ResolvedFulfilment f, CurrentUser user) {
        String type = pay == null ? null : CheckoutValidator.trim(pay.type());
        if (total.signum() <= 0) {
            PaymentMethod m = type == null || type.isEmpty() ? PaymentMethod.FPX : methodOf(type);
            return new PaymentChoice(m, null);
        }
        if (type == null) throw ApiException.validation("payment.type", "Choose a payment method.");
        switch (type) {
            case "fpx" -> {
                if (pay.bank() == null || !OrderLabels.FPX_BANKS.contains(pay.bank())) throw ApiException.validation("payment.bank", "Choose your bank.");
                return new PaymentChoice(PaymentMethod.FPX, pay.bank());
            }
            case "ewallet" -> {
                if (pay.wallet() == null || !OrderLabels.EWALLETS.containsKey(pay.wallet())) throw ApiException.validation("payment.wallet", "Choose an e-wallet.");
                return new PaymentChoice(PaymentMethod.EWALLET, pay.wallet());
            }
            case "card" -> {
                String cardId = firstNonBlank(pay.cardId(), pay.card());
                if (cardId == null || "new".equals(cardId) || !user.isAuthenticated()) return new PaymentChoice(PaymentMethod.CARD, "new");
                return customers.cards().stream().filter(c -> cardId.equals(c.id())).findFirst()
                        .map(c -> new PaymentChoice(PaymentMethod.CARD, c.label()))
                        .orElseThrow(() -> ApiException.validation("payment.cardId", "That saved card is no longer available."));
            }
            case "cod" -> {
                if (f.pickup()) throw ApiException.businessRule("COD_LIMIT", "Cash on delivery is not available for Self Pickup.");
                if (total.compareTo(props.codMaxAmount()) > 0) {
                    throw ApiException.businessRule("COD_LIMIT", "Cash on delivery is for orders up to RM"
                            + props.codMaxAmount().stripTrailingZeros().toPlainString() + ".");
                }
                return new PaymentChoice(PaymentMethod.COD, null);
            }
            default -> throw ApiException.validation("payment.type", "Choose a payment method.");
        }
    }

    private static PaymentMethod methodOf(String type) {
        return switch (type) {
            case "card" -> PaymentMethod.CARD;
            case "ewallet" -> PaymentMethod.EWALLET;
            case "cod" -> PaymentMethod.COD;
            default -> PaymentMethod.FPX;
        };
    }

    // ------------------------------------------------------------------ the shared checks

    /** Fields, cart, catalogue, delivery, rewards, pricing (+ stock when placing). No writes. */
    Priced price(ValidateCheckoutRequest r, CurrentUser user, String cartIdHeader, boolean persist, boolean checkStock) {
        FulfilmentInput f = r.fulfilment();
        String type = CheckoutValidator.type(f);
        String method = CheckoutValidator.method(f);
        boolean savedAddress = !"pickup".equals(type) && user.isAuthenticated() && f != null && !CheckoutValidator.trim(f.addressId()).isEmpty();

        // 1. the form
        Map<String, String> fields = CheckoutValidator.fields(f, r.contact(), savedAddress);
        AddressInput address = null;
        if (savedAddress) {
            String id = f.addressId().trim();
            Optional<CustomerClient.Address> saved = customers.addresses().stream().filter(a -> id.equals(a.id())).findFirst();
            if (saved.isEmpty()) fields.put("addressId", "Choose one of your saved addresses.");
            else {
                CustomerClient.Address a = saved.get();
                address = new AddressInput(a.label(), a.fullName(), a.phone(), a.line1(), a.line2(), a.city(), a.state(), a.postcode());
            }
        } else if (!"pickup".equals(type) && f != null && f.address() != null) {
            AddressInput a = f.address();
            String name = firstNonBlank(a.fullName(), r.contact() == null ? null : r.contact().fullName());
            String phone = firstNonBlank(a.phone(), r.contact() == null ? null : r.contact().phone());
            address = new AddressInput(firstNonBlank(a.label(), "Delivery address"), name, phone, trimOrNull(a.line1()),
                    trimOrNull(a.line2()), trimOrNull(a.city()), trimOrNull(a.state()), trimOrNull(a.postcode()));
        }
        LocalDate date = null;
        if ("pickup".equals(type) && !fields.containsKey("pickup.date")) {
            date = parseDate(f.date());
            if (date == null) fields.put("pickup.date", "Choose a pick-up date.");
        }
        if (!fields.isEmpty()) throw ApiException.validation(fields);

        String cartId = cartId(user, cartIdHeader);
        String label = OrderLabels.deliveryMethod(method);
        String postcode = address == null ? null : address.postcode();
        if (!"pickup".equals(type) && !CheckoutValidator.DELIVERY_METHODS.contains(method)) {
            throw ApiException.businessRule("METHOD_UNAVAILABLE", label + " is not available for " + postcode + ".");
        }
        String slot = null;
        if (CheckoutValidator.needsDateAndSlot(method) && !"pickup".equals(type)) {
            date = parseDate(f.date());
            if (date == null) throw ApiException.businessRule("DATE_UNAVAILABLE", "Choose an available date for " + label + ".");
            if (CheckoutValidator.trim(f.slot()).isEmpty()) throw ApiException.businessRule("SLOT_FULL", "Choose an available time slot for " + label + ".");
        }
        if (CheckoutValidator.needsDateAndSlot(method)) slot = f.slot().trim();

        // 2. cart + catalogue
        CartSnapshot c = cart.get(cartId);
        Set<String> wanted = r.lineKeys() == null || r.lineKeys().isEmpty() ? null : new HashSet<>(r.lineKeys());
        List<CartLine> selected = c.lines().stream()
                .filter(l -> wanted == null ? l.isSelected() : wanted.contains(l.key()))
                .filter(l -> l.quantity() > 0).toList();
        if (selected.isEmpty()) throw ApiException.businessRule("CART_EMPTY", "Tick at least one item in your cart to check out.");
        Set<String> slugs = new java.util.LinkedHashSet<>();
        for (CartLine l : selected) {
            if (l.slug() == null) throw ApiException.businessRule("PRODUCT_UNAVAILABLE", "An item in your cart is no longer available.");
            slugs.add(l.slug());
        }
        Map<String, ProductSnapshot> bySlug = catalog.snapshot(slugs).stream()
                .collect(Collectors.toMap(s -> s.slug().toLowerCase(), Function.identity(), (a, b) -> a));
        List<PricedLine> lines = new ArrayList<>();
        for (CartLine l : selected) lines.add(priceLine(l, bySlug.get(l.slug().toLowerCase())));
        BigDecimal subtotal = Money.of(lines.stream().map(PricedLine::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add));

        // 3. delivery: zone, fee, date / slot
        if ("express".equals(method)) date = LocalDate.now(clock.withZone(KL));
        FeeResponse fee = delivery.fee(new FeeRequest(user.userId(), postcode, method, subtotal, date, slot,
                "pickup".equals(type) ? f.storeId().trim() : null));
        checkFee(fee, type, method, postcode);
        if ("standard".equals(method)) date = fee.date();   // the next delivery day, when dm-delivery-app-service says

        StoreView store = null;
        if ("pickup".equals(type)) {
            String storeId = f.storeId().trim();
            store = delivery.pickupStores().stream().filter(s -> storeId.equalsIgnoreCase(s.id())).findFirst()
                    .map(s -> new StoreView(s.id(), s.name(), s.address(), s.hours()))
                    .orElse(new StoreView(storeId, storeId, null, null));
        }
        List<String> handling = "special".equals(method) ? f.handlingOrEmpty() : List.of();
        String notes = "special".equals(method) ? trimOrNull(f.notes()) : null;
        ResolvedFulfilment resolved = new ResolvedFulfilment(type, method, date, slot, address,
                savedAddress ? f.addressId().trim() : (address == null ? null : "new"),
                store == null ? null : store.id(), store, handling, notes,
                fee.zoneId() == null ? null : String.valueOf(fee.zoneId()), fee.zoneName());

        // 4. rewards + pricing (the only source of the totals)
        BigDecimal shipping = Money.of(fee.fee());
        boolean usePoints = bool(r.usePoints(), c.meta() == null ? null : c.meta().usePoints());
        boolean useWallet = bool(r.useWallet(), c.meta() == null ? null : c.meta().useWallet());
        PointsRedemption points = PointsRedemption.NONE;
        BigDecimal wallet = Money.ZERO;
        if (user.isAuthenticated() && (usePoints || useWallet)) {
            Balances b = loyalty.balances(user.requireCustomerId());
            points = TotalsCalculator.redeemPoints(b, subtotal, usePoints);
            wallet = TotalsCalculator.walletCap(b, useWallet, subtotal, shipping, points.amount());
        }
        String coupon = firstNonBlank(r.coupon(), c.meta() == null ? null : c.meta().couponCode(), c.coupon());
        QuoteResponse quote = pricing.quote(new QuoteRequest(user.userId(), coupon, shipping, points.points(),
                points.amount(), wallet, persist, lines.stream().map(pl -> new QuoteLine(pl.product().productId(),
                        pl.product().slug(), pl.product().categorySlug(), pl.variant().variantId(), pl.quantity(),
                        pl.unitPrice(), pl.optionsPrice(), pl.lineTotal())).toList()));
        if (coupon != null && Boolean.FALSE.equals(quote.couponValid())) {
            throw ApiException.businessRule("PROMO_INVALID",
                    quote.couponMessage() == null ? "Promo code " + coupon + " can't be used on this order." : quote.couponMessage());
        }
        Breakdown totals = TotalsCalculator.fromQuote(quote);
        if (totals.subtotal().compareTo(subtotal) != 0) {
            throw ApiException.businessRule("PRICE_CHANGED", "Prices changed since you added these items. Please review your cart.");
        }

        // 5. stock, right before placing (every short line listed)
        if (checkStock) {
            List<Availability> stock = inventory.availability(new AvailabilityRequest(lines.stream()
                    .map(pl -> new InventoryClient.Line(pl.product().productId(), pl.variant().variantId(), pl.quantity(), pl.estimatedGrams()))
                    .toList()));
            checkStock(lines, stock);
        }

        BigDecimal hold = TotalsCalculator.weightHold(lines.stream()
                .map(pl -> new WeighedLine(pl.lineTotal(), pl.product().soldByWeight())).toList(), props.weightHoldRate());
        int earn = TotalsCalculator.pointsToEarn(totals.total(), props.pointsPerRinggit());
        return new Priced(cartId, c, lines, fee, quote, totals, hold, earn, resolved);
    }

    /** dm-delivery-app-service's verdict → the prototype's messages. */
    static void checkFee(FeeResponse fee, String type, String method, String postcode) {
        String label = OrderLabels.deliveryMethod(method);
        String reason = fee.reason() == null ? "" : fee.reason();
        if ("pickup".equals(type)) {
            if (!fee.available()) {
                switch (reason) {
                    case "PICKUP_STORE_UNKNOWN" -> throw ApiException.validation("pickup.storeId", "Choose a pick-up store.");
                    case "DATE_UNAVAILABLE" -> throw ApiException.validation("pickup.date", "Choose a pick-up date.");
                    default -> throw ApiException.businessRule("METHOD_UNAVAILABLE", "Self Pickup is not available right now.");
                }
            }
            if (Boolean.FALSE.equals(fee.slotAvailable())) throw ApiException.validation("pickup.slot", "Choose a pick-up time.");
            return;
        }
        if (!fee.available()) {
            switch (reason) {
                case "OUT_OF_AREA" -> throw ApiException.businessRule("OUT_OF_AREA",
                        "Postcode " + postcode + " is outside our delivery area — choose Self Pick Up.");
                case "DATE_UNAVAILABLE" -> {
                    if (CheckoutValidator.needsDateAndSlot(method)) {
                        throw ApiException.businessRule("DATE_UNAVAILABLE", "Choose an available date for " + label + ".");
                    }
                    throw ApiException.businessRule("METHOD_UNAVAILABLE", label + " is not available for " + postcode + ".");
                }
                case "SLOT_FULL", "SLOT_UNKNOWN" -> throw ApiException.businessRule("SLOT_FULL", "Choose an available time slot for " + label + ".");
                default -> throw ApiException.businessRule("METHOD_UNAVAILABLE", label + " is not available for " + postcode + ".");
            }
        }
        if (CheckoutValidator.needsDateAndSlot(method) && Boolean.FALSE.equals(fee.slotAvailable())) {
            throw ApiException.businessRule("SLOT_FULL", "Choose an available time slot for " + label + ".");
        }
    }

    static PricedLine priceLine(CartLine l, ProductSnapshot p) {
        String name = l.product() != null && l.product().name() != null ? l.product().name() : l.slug();
        if (p == null || !p.active()) {
            throw ApiException.businessRule("PRODUCT_UNAVAILABLE", name + " is no longer available. Please update your cart.");
        }
        Variant v = findVariant(l, p);
        if (v == null || v.price() == null) {
            throw ApiException.businessRule("PRODUCT_UNAVAILABLE", p.name() + ": that size is no longer available.");
        }
        if (l.quantity() < 1 || l.quantity() > 99) throw ApiException.validation("qty", "Quantity must be 1-99");
        List<ChosenOption> options = new ArrayList<>();
        if (l.cut() != null && !l.cut().isBlank()) options.add(findOption(p, l.cut(), true));
        for (String addon : l.addonsOrEmpty()) options.add(findOption(p, addon, false));
        BigDecimal unit = Money.of(v.price());
        BigDecimal extra = Money.of(options.stream().map(ChosenOption::price).reduce(BigDecimal.ZERO, BigDecimal::add));
        if (l.unitPrice() != null && !Money.same(l.unitPrice(), unit.add(extra)) && !Money.same(l.unitPrice(), unit)) {
            throw ApiException.businessRule("PRICE_CHANGED", "Prices changed since you added these items. Please review your cart.");
        }
        BigDecimal lineTotal = Money.of(unit.add(extra).multiply(BigDecimal.valueOf(l.quantity())));
        Integer grams = null;
        if (p.soldByWeight()) {
            grams = l.estGrams() != null && l.estGrams() > 0 ? l.estGrams()
                    : v.grams() == null ? null : v.grams() * l.quantity();
            if (grams == null) throw ApiException.businessRule("PRODUCT_UNAVAILABLE", p.name() + " has no weight; please re-add it.");
        }
        return new PricedLine(l, p, v, options, l.quantity(), unit, extra, lineTotal, grams);
    }

    private static Variant findVariant(CartLine l, ProductSnapshot p) {
        Long id = l.numericVariantId();
        String code = l.variantCode();
        String label = l.product() == null ? null : l.product().variantLabel();
        for (Variant v : p.variants()) {
            if (id != null && id.equals(v.variantId())) return v;
            if (code != null && code.equalsIgnoreCase(v.code())) return v;
        }
        for (Variant v : p.variants()) if (label != null && label.equalsIgnoreCase(v.label())) return v;
        return id == null && code == null && label == null && p.variants().size() == 1 ? p.variants().getFirst() : null;
    }

    private static ChosenOption findOption(ProductSnapshot p, String label, boolean cut) {
        List<OptionGroup> groups = new ArrayList<>(p.optionGroups());
        // a cut is looked up in the "cutting" group first, add-ons in the other groups first
        groups.sort(java.util.Comparator.comparingInt(g -> "cutting".equalsIgnoreCase(g.code()) == cut ? 0 : 1));
        for (OptionGroup g : groups) {
            for (Choice ch : g.choices()) {
                if (label.equalsIgnoreCase(ch.label()) || label.equalsIgnoreCase(ch.code())) {
                    String choiceCode = ch.code() != null ? ch.code() : ch.label().toLowerCase().replaceAll("[^a-z0-9]+", "-");
                    return new ChosenOption(g.code(), choiceCode, ch.label(), Money.of(ch.price()));
                }
            }
        }
        throw ApiException.businessRule("OPTION_UNAVAILABLE", p.name() + ": \"" + label + "\" is no longer offered. Please update your cart.");
    }

    /**
     * Prototype checkStock(): every short line, one sentence each, in one OUT_OF_STOCK message
     * ("Wild Grouper (500 g): only 2 left. Update your cart. Tiger Prawns (1 kg): now out of stock. Update your cart.").
     */
    static void checkStock(List<PricedLine> lines, List<Availability> stock) {
        List<String> short_ = new ArrayList<>();
        for (PricedLine pl : lines) {
            Availability a = stock.stream()
                    .filter(s -> Objects.equals(s.productId(), pl.product().productId()) && Objects.equals(s.variantId(), pl.variant().variantId()))
                    .findFirst().orElse(null);
            boolean ok = a != null && a.inStock();
            if (ok && a.available() != null) {
                BigDecimal need = "gram".equals(a.unit()) && pl.estimatedGrams() != null
                        ? BigDecimal.valueOf(pl.estimatedGrams()) : BigDecimal.valueOf(pl.quantity());
                ok = a.available().compareTo(need) >= 0;
            }
            if (!ok) {
                boolean none = a == null || a.available() == null || a.available().signum() <= 0 || "gram".equals(a.unit());
                String left = none ? "now out of stock" : "only " + a.available().stripTrailingZeros().toPlainString() + " left";
                short_.add(pl.product().name() + " (" + pl.variant().label() + "): " + left + ". Update your cart.");
            }
        }
        if (!short_.isEmpty()) throw ApiException.businessRule("OUT_OF_STOCK", String.join(" ", short_));
    }

    private static void requireShopper(CurrentUser user) {
        if (user.isAdmin()) {
            throw ApiException.forbidden("Staff accounts can't place orders. Log in as a customer.");
        }
    }

    private static String cartId(CurrentUser user, String header) {
        if (user.isAuthenticated()) return "c-" + user.requireCustomerId();
        if (header == null || header.isBlank()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "CART_REQUIRED", "Send the X-Cart-Id header for guest checkout.",
                    Map.of("X-Cart-Id", "Required for guests"));
        }
        return header.trim();
    }

    static FulfilmentView fulfilmentView(ResolvedFulfilment f, String orderNote) {
        AddressInput a = f.address();
        ZoneView zone = f.zoneId() == null ? null : new ZoneView(f.zoneId(), f.zoneName());
        AddressView address = f.pickup() || a == null ? null : new AddressView(f.addressId() == null ? "new" : f.addressId(),
                a.label(), a.fullName(), a.phone(), a.line1(), a.line2(), a.city(), a.state(), a.postcode(), zone);
        return new FulfilmentView(f.type(), f.method(), f.date(), f.slot(), address, f.store(), zone, f.handling(),
                joinNotes(orderNote, f.notes()));
    }

    /** Fulfilment.note: the order note and the special-delivery notes, " · " between them. */
    static String joinNotes(String orderNote, String specialNotes) {
        List<String> parts = new ArrayList<>();
        if (orderNote != null && !orderNote.isBlank()) parts.add(orderNote.trim());
        if (specialNotes != null && !specialNotes.isBlank()) parts.add(specialNotes.trim());
        return String.join(" · ", parts);
    }

    static TotalsView totalsView(Priced p) {
        Breakdown t = p.totals();
        BigDecimal freeOver = p.fee() == null ? null : p.fee().freeOver();
        BigDecimal toFree = freeOver == null ? null : Money.max0(freeOver.subtract(t.subtotal()));
        return TotalsView.builder()
                .itemCount(p.lines().stream().mapToInt(PricedLine::quantity).sum())
                .subtotal(t.subtotal()).discount(t.couponDiscount())
                .promotions(p.quote().promotions().stream().map(x -> new PromotionView(x.id(), x.name(), Money.of(x.amount()))).toList())
                .promoTotal(t.promotionDiscount()).shipping(t.shipping()).shippingSaved(t.shippingDiscount()).sst(t.sst())
                .taxRate(p.quote().taxRate()).pointsUsed(t.pointsUsed()).pointsAmount(t.pointsAmount())
                .walletAmount(t.walletAmount()).total(t.total()).weightHold(p.weightHold()).pointsToEarn(p.pointsToEarn())
                .freeOver(freeOver).amountToFreeShipping(toFree)
                .currency("MYR").build();
    }

    private static LocalDate parseDate(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return LocalDate.parse(s.trim().length() > 10 ? s.trim().substring(0, 10) : s.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static boolean bool(Boolean a, Boolean b) {
        return a != null ? a : Boolean.TRUE.equals(b);
    }

    private static String trimOrNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    static String firstNonBlank(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v.trim();
        return null;
    }
}
