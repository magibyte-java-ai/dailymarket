package com.dailymarket.cart.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.dailymarket.cart.client.CatalogClient;
import com.dailymarket.cart.client.ClientModels.Availability;
import com.dailymarket.cart.client.ClientModels.AvailabilityLine;
import com.dailymarket.cart.client.ClientModels.Balances;
import com.dailymarket.cart.client.ClientModels.Choice;
import com.dailymarket.cart.client.ClientModels.CouponValidation;
import com.dailymarket.cart.client.ClientModels.Fee;
import com.dailymarket.cart.client.ClientModels.OptionGroup;
import com.dailymarket.cart.client.ClientModels.ProductSnapshot;
import com.dailymarket.cart.client.ClientModels.Quote;
import com.dailymarket.cart.client.ClientModels.QuoteRequest;
import com.dailymarket.cart.client.ClientModels.Variant;
import com.dailymarket.cart.client.DeliveryClient;
import com.dailymarket.cart.client.InventoryClient;
import com.dailymarket.cart.client.LoyaltyClient;
import com.dailymarket.cart.client.PricingClient;
import com.dailymarket.cart.config.CartProperties;
import com.dailymarket.cart.domain.CartMeta;
import com.dailymarket.cart.dto.CartDtos.AddItemRequest;
import com.dailymarket.cart.dto.CartDtos.Cart;
import com.dailymarket.cart.dto.CartDtos.SelectRequest;
import com.dailymarket.cart.dto.CartDtos.UpdateItemRequest;
import com.dailymarket.cart.support.InMemoryCartStore;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.OrderEvents.OrderCreatedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderLine;
import com.dailymarket.platform.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

class CartServiceTest {

    InMemoryCartStore store = new InMemoryCartStore();
    CatalogClient catalog = mock(CatalogClient.class);
    InventoryClient inventory = mock(InventoryClient.class);
    PricingClient pricing = mock(PricingClient.class);
    DeliveryClient delivery = mock(DeliveryClient.class);
    LoyaltyClient loyalty = mock(LoyaltyClient.class);
    CartProperties props = new CartProperties(null, null, null, 10, 100, "standard");
    CartService service;

    static final ProductSnapshot GROUPER = new ProductSnapshot(1L, "wild-grouper", "Wild Grouper", "img", "fish", "whole-fish", true, true,
            List.of(new Variant(1L, "500g", "500 g", 500, new BigDecimal("39.00"), null, "WG-500", true),
                    new Variant(2L, "550g", "550 g", 550, new BigDecimal("42.90"), null, "WG-550", false)),
            List.of(new OptionGroup("cutting", "Cutting Type", "single", List.of(new Choice("fillet", "Fillet", new BigDecimal("6.00")),
                            new Choice("whole-fish", "Whole Fish", new BigDecimal("2.00")))),
                    new OptionGroup("packaging", "Packaging Type", "multi", List.of(new Choice("vacuum-pack", "Vacuum Pack", BigDecimal.ZERO)))));
    static final ProductSnapshot SEA_BASS = new ProductSnapshot(3L, "sea-bass", "Whole Sea Bass", null, "fish", null, false, true,
            List.of(new Variant(4L, "small", "Small (600 g)", null, new BigDecimal("12.40"), null, "SB-S", true)), List.of());

    @BeforeEach
    void setUp() {
        service = new CartService(store, new CartViewBuilder(catalog, inventory, pricing, delivery, loyalty, props),
                catalog, inventory, pricing, loyalty, props);
        when(catalog.snapshot(any())).thenAnswer(inv -> {
            java.util.Collection<String> slugs = inv.getArgument(0);
            return List.of(GROUPER, SEA_BASS).stream().filter(p -> slugs.contains(p.slug())).toList();
        });
        when(inventory.availability(anyList())).thenAnswer(inv -> {
            List<AvailabilityLine> lines = inv.getArgument(0);
            return lines.stream().map(l -> l.grams() != null
                    ? new Availability(l.productId(), l.variantId(), "gram", 6000, l.grams() * l.quantity() <= 6000, false)
                    : new Availability(l.productId(), l.variantId(), "each", 18, l.quantity() <= 18, false)).toList();
        });
        when(delivery.fee(any())).thenReturn(new Fee(new BigDecimal("8.00"), new BigDecimal("120.00"), true, true, 1L, null));
        when(delivery.location(anyLong())).thenReturn(Optional.empty());
        when(pricing.quote(any())).thenAnswer(inv -> fakeQuote(inv.getArgument(0)));
    }

    /** Pricing echo: subtotal of the lines + shipping (free from freeOver). */
    static Quote fakeQuote(QuoteRequest r) {
        BigDecimal sub = r.lines().stream().map(l -> l.lineTotal()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal ship = r.shipping() == null ? null
                : r.freeOver() != null && sub.compareTo(r.freeOver()) >= 0 ? BigDecimal.ZERO.setScale(2) : r.shipping();
        return new Quote(sub, BigDecimal.ZERO, List.of(), BigDecimal.ZERO, ship, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("0.05"), 0, BigDecimal.ZERO, BigDecimal.ZERO, ship == null ? sub : sub.add(ship), r.couponCode(), null, null, null);
    }

    static final CartService.View STANDARD = CartService.View.of("50450", "standard");

    private Cart add(String cartId, String product, String variant, int qty, String cut, List<String> addons) {
        return service.addItem(cartId, null, new AddItemRequest(product, variant, qty, cut, addons));
    }

    @Test
    void addItemValidatesAgainstTheCatalogAndPricesOnRead() {
        add("g-aaaaaaaaaaaaaaaa", "wild-grouper", "500g", 2, "Fillet", List.of("vacuum-pack"));
        Cart cart = service.get("g-aaaaaaaaaaaaaaaa", STANDARD);
        assertThat(cart.lines()).singleElement().satisfies(l -> {
            assertThat(l.key()).isEqualTo("wild-grouper|500g|fillet|vacuum-pack");
            assertThat(l.cut()).isEqualTo("Fillet");
            assertThat(l.addons()).containsExactly("Vacuum Pack");
            assertThat(l.unitPrice()).isEqualByComparingTo("39.00");
            assertThat(l.optionsExtra()).isEqualByComparingTo("6.00");
            assertThat(l.lineTotal()).isEqualByComparingTo("90.00");
            assertThat(l.estGrams()).isEqualTo(1000);
            assertThat(l.stock()).isEqualTo(12);   // 6000 g / 500 g
        });
        assertThat(cart.totals().subtotal()).isEqualByComparingTo("90.00");
        assertThat(cart.totals().shipping()).isEqualByComparingTo("8.00");
        assertThat(cart.totals().total()).isEqualByComparingTo("98.00");
        assertThat(cart.totals().amountToFreeShipping()).isEqualByComparingTo("30.00");
        assertThat(cart.totals().weightHold()).isEqualByComparingTo("9.00");   // 10% of RM90 sold by weight
        assertThat(cart.warnings()).isNull();
        assertThat(cart.lines().get(0).options()).extracting(o -> o.group() + ": " + o.label() + " +" + o.price())
                .containsExactly("Cutting Type: Fillet +6.00", "Packaging Type: Vacuum Pack +0");
        assertThat(cart.lines().get(0).product().canEdit()).isTrue();
    }

    @Test
    void withoutADeliveryMethodShippingIsNullButFreeDeliveryProgressIsShown() {
        add("g-aaaaaaaaaaaaaaaa", "sea-bass", "small", 2, null, null);
        Cart cart = service.get("g-aaaaaaaaaaaaaaaa", (String) null);
        assertThat(cart.totals().shipping()).isNull();
        assertThat(cart.totals().total()).isEqualByComparingTo("24.80");
        assertThat(cart.totals().freeOver()).isEqualByComparingTo("120.00");
        assertThat(cart.totals().amountToFreeShipping()).isEqualByComparingTo("95.20");
        assertThat(cart.lines().get(0).product().canEdit()).isFalse();   // one size, no options
        // with the standard method the fee is charged, and from RM120 it is free
        assertThat(service.get("g-aaaaaaaaaaaaaaaa", STANDARD).totals().shipping()).isEqualByComparingTo("8.00");
        Cart big = service.updateItem("g-aaaaaaaaaaaaaaaa", "sea-bass|small||", new UpdateItemRequest(10, null, null, null), STANDARD);
        assertThat(big.totals().shipping()).isEqualByComparingTo("0");
        assertThat(big.totals().amountToFreeShipping()).isEqualByComparingTo("0");   // net RM124 ≥ RM120
    }

    @Test
    void aMethodNotOfferedInTheZoneLeavesShippingNull() {
        when(delivery.fee(org.mockito.ArgumentMatchers.argThat(r -> r != null && "express".equals(r.method()))))
                .thenReturn(new Fee(null, null, false, false, 4L, "NOT_OFFERED"));
        add("g-aaaaaaaaaaaaaaaa", "sea-bass", "small", 1, null, null);
        Cart cart = service.get("g-aaaaaaaaaaaaaaaa", CartService.View.of("41000", "express"));
        assertThat(cart.totals().shipping()).isNull();
    }

    @Test
    void stockProblemsBecomeReadableWarnings() {
        add("g-aaaaaaaaaaaaaaaa", "sea-bass", "small", 5, null, null);
        org.mockito.Mockito.doReturn(List.of(new Availability(3L, 4L, "each", 2, false, true))).when(inventory).availability(anyList());
        Cart cart = service.get("g-aaaaaaaaaaaaaaaa", (String) null);
        assertThat(cart.warnings()).contains("Whole Sea Bass (Small (600 g)): only 2 left. Update your cart.");
        assertThat(cart.lines().get(0).product().maxQty()).isEqualTo(2);
    }

    @Test
    void linesShowTheirRunningPromotion() {
        when(pricing.automaticPromotions()).thenReturn(List.of(
                new com.dailymarket.cart.client.ClientModels.AutomaticPromotion("flash-shellfish", "Flash sale: 15% off shellfish",
                        "percent", "shellfish", List.of("shellfish"), List.of()),
                new com.dailymarket.cart.client.ClientModels.AutomaticPromotion("bogo-sea-bass", "Buy 2 sea bass, get 1 free",
                        "bxgy", null, List.of(), List.of("sea-bass"))));
        Cart cart = add("g-aaaaaaaaaaaaaaaa", "sea-bass", "small", 1, null, null);
        assertThat(cart.lines().get(0).promotion()).isEqualTo("Buy 2 sea bass, get 1 free");
    }

    @Test
    void editingALineChangesSizeAndClearsTheCutWhenNoneIsSent() {
        add("g-aaaaaaaaaaaaaaaa", "wild-grouper", "500g", 1, "fillet", List.of("vacuum-pack"));
        Cart cart = service.updateItem("g-aaaaaaaaaaaaaaaa", "wild-grouper|500g|fillet|vacuum-pack",
                new UpdateItemRequest(2, "550g", null, List.of()));
        assertThat(cart.lines()).singleElement().satisfies(l -> {
            assertThat(l.key()).isEqualTo("wild-grouper|550g||");
            assertThat(l.qty()).isEqualTo(2);
            assertThat(l.cut()).isNull();
        });
    }

    @Test
    void substitutionDefaultMovesTheLinesOnTheOldDefault() {
        add("g-aaaaaaaaaaaaaaaa", "sea-bass", "small", 1, null, null);
        add("g-aaaaaaaaaaaaaaaa", "wild-grouper", "500g", 1, null, null);
        service.substitution("g-aaaaaaaaaaaaaaaa", "wild-grouper|500g||", "refund");
        var res = service.substitutionDefault("g-aaaaaaaaaaaaaaaa", null, "call");
        assertThat(res.substitutionDefault()).isEqualTo("call");
        assertThat(res.cart().lines()).extracting(l -> l.productId() + "=" + l.substitution())
                .containsExactlyInAnyOrder("sea-bass=call", "wild-grouper=refund");
    }

    @Test
    void sameChoicesAddUpOnOneLine() {
        add("g-aaaaaaaaaaaaaaaa", "sea-bass", null, 2, null, null);
        Cart cart = add("g-aaaaaaaaaaaaaaaa", "sea-bass", "small", 3, null, null);
        assertThat(cart.lines()).singleElement().satisfies(l -> assertThat(l.qty()).isEqualTo(5));
    }

    @Test
    void unknownSizeOrOptionIsRejected() {
        assertThatThrownBy(() -> add("g-aaaaaaaaaaaaaaaa", "wild-grouper", null, 1, null, null))
                .isInstanceOf(ApiException.class).hasMessageContaining("Pick a size");
        assertThatThrownBy(() -> add("g-aaaaaaaaaaaaaaaa", "wild-grouper", "500g", 1, "Butterfly", null))
                .isInstanceOf(ApiException.class).hasMessageContaining("Unknown option");
        assertThatThrownBy(() -> add("g-aaaaaaaaaaaaaaaa", "nope", "x", 1, null, null))
                .isInstanceOf(ApiException.class).satisfies(e -> assertThat(((ApiException) e).reason()).isEqualTo("PRODUCT_NOT_FOUND"));
    }

    @Test
    void outOfStockAndMaxQuantity() {
        org.mockito.Mockito.doReturn(List.of(new Availability(3L, 4L, "each", 0, false, true))).when(inventory).availability(anyList());
        assertThatThrownBy(() -> add("g-aaaaaaaaaaaaaaaa", "sea-bass", "small", 1, null, null))
                .satisfies(e -> assertThat(((ApiException) e).reason()).isEqualTo("OUT_OF_STOCK"));
        org.mockito.Mockito.doReturn(List.of(new Availability(3L, 4L, "each", 18, true, false))).when(inventory).availability(anyList());
        // like the prototype: quantities are capped at min(stock, 10); adding to a full line is MAX_QTY
        assertThat(add("g-aaaaaaaaaaaaaaaa", "sea-bass", "small", 11, null, null).lines().get(0).qty()).isEqualTo(10);
        assertThatThrownBy(() -> add("g-aaaaaaaaaaaaaaaa", "sea-bass", "small", 1, null, null))
                .satisfies(e -> assertThat(((ApiException) e).reason()).isEqualTo("MAX_QTY"));
        org.mockito.Mockito.doReturn(List.of(new Availability(3L, 4L, "each", 3, true, true))).when(inventory).availability(anyList());
        Cart capped = service.updateItem("g-aaaaaaaaaaaaaaaa", "sea-bass|small||", new UpdateItemRequest(8, null, null, null));
        assertThat(capped.lines().get(0).qty()).isEqualTo(3);
    }

    @Test
    void inventoryDownStillAddsAndTheCartRenders() {
        org.mockito.Mockito.doThrow(new ResourceAccessException("down")).when(inventory).availability(anyList());
        Cart cart = add("g-aaaaaaaaaaaaaaaa", "sea-bass", "small", 2, null, null);
        assertThat(cart.lines()).hasSize(1);
        assertThat(cart.warnings()).contains(CartViewBuilder.STOCK_UNKNOWN);
    }

    @Test
    void pricingAndDeliveryDownDegradeInsteadOfFailing() {
        add("g-aaaaaaaaaaaaaaaa", "sea-bass", "small", 2, null, null);
        org.mockito.Mockito.doThrow(new ResourceAccessException("down")).when(pricing).quote(any());
        org.mockito.Mockito.doThrow(new ResourceAccessException("down")).when(delivery).fee(any());
        Cart cart = service.get("g-aaaaaaaaaaaaaaaa", (String) null);
        assertThat(cart.lines()).singleElement().satisfies(l -> assertThat(l.lineTotal()).isEqualByComparingTo("24.80"));
        assertThat(cart.warnings()).contains(CartViewBuilder.PRICING_UNAVAILABLE, CartViewBuilder.SHIPPING_UNKNOWN);
        assertThat(cart.totals().estimated()).isTrue();
        assertThat(cart.totals().shipping()).isNull();
        assertThat(cart.totals().total()).isEqualByComparingTo("24.80");
    }

    @Test
    void catalogDownStillShowsTheLines() {
        add("g-aaaaaaaaaaaaaaaa", "sea-bass", "small", 2, null, null);
        org.mockito.Mockito.doThrow(new ResourceAccessException("down")).when(catalog).snapshot(any());
        Cart cart = service.get("g-aaaaaaaaaaaaaaaa", (String) null);
        assertThat(cart.lines()).singleElement().satisfies(l -> {
            assertThat(l.productId()).isEqualTo("sea-bass");
            assertThat(l.lineTotal()).isNull();
        });
        assertThat(cart.totals()).isNull();
        assertThat(cart.warnings()).containsExactly(CartViewBuilder.CATALOG_UNAVAILABLE);
    }

    @Test
    void changingOptionsMovesTheLineToANewKeyAndMergesDuplicates() {
        add("g-aaaaaaaaaaaaaaaa", "wild-grouper", "500g", 1, "fillet", null);
        add("g-aaaaaaaaaaaaaaaa", "wild-grouper", "500g", 2, "whole-fish", null);
        Cart cart = service.updateItem("g-aaaaaaaaaaaaaaaa", "wild-grouper|500g|fillet|", new UpdateItemRequest(null, null, "Whole Fish", null));
        assertThat(cart.lines()).singleElement().satisfies(l -> {
            assertThat(l.key()).isEqualTo("wild-grouper|500g|whole-fish|");
            assertThat(l.qty()).isEqualTo(3);
        });
        assertThatThrownBy(() -> service.updateItem("g-aaaaaaaaaaaaaaaa", "missing|x||", new UpdateItemRequest(2, null, null, null)))
                .hasMessage("That item is no longer in your cart.");
        Cart removed = service.updateItem("g-aaaaaaaaaaaaaaaa", "wild-grouper|500g|whole-fish|", new UpdateItemRequest(0, null, null, null));
        assertThat(removed.lines()).isEmpty();
    }

    @Test
    void unselectedLinesAreNotBilled() {
        add("g-aaaaaaaaaaaaaaaa", "sea-bass", "small", 2, null, null);
        Cart cart = service.select("g-aaaaaaaaaaaaaaaa", new SelectRequest(null, false, true));
        assertThat(cart.lines()).allMatch(l -> !l.selected());
        assertThat(cart.totals().itemCount()).isZero();
        assertThat(cart.totals().total()).isEqualByComparingTo("0");
    }

    @Test
    void customerLoginMergesTheGuestCart() {
        add("g-aaaaaaaaaaaaaaaa", "sea-bass", "small", 4, null, null);
        add("g-aaaaaaaaaaaaaaaa", "wild-grouper", "500g", 1, null, null);
        store.saveMeta("g-aaaaaaaaaaaaaaaa", CartMeta.EMPTY.withCoupon("SAVE10"));
        add("c-1", "sea-bass", "small", 8, null, null);

        CurrentUser customer = new CurrentUser(1L, null, "Ann", Set.of("CUSTOMER"), Set.of());
        String id = service.resolve(customer, "g-aaaaaaaaaaaaaaaa");

        assertThat(id).isEqualTo("c-1");
        Cart cart = service.get("c-1", (String) null);
        assertThat(cart.lines()).extracting(l -> l.key() + "=" + l.qty())
                .containsExactlyInAnyOrder("sea-bass|small||=10", "wild-grouper|500g||=1");   // 4 + 8 capped at 10
        assertThat(cart.coupon()).isEqualTo("SAVE10");
        assertThat(store.load("g-aaaaaaaaaaaaaaaa").exists()).isFalse();
    }

    @Test
    void guestsCannotUseCustomerCartIds() {
        assertThat(service.resolve(CurrentUser.anonymous(), "c-1")).startsWith("g-").isNotEqualTo("c-1");
        assertThat(service.resolve(CurrentUser.anonymous(), "g-aaaaaaaaaaaaaaaa")).isEqualTo("g-aaaaaaaaaaaaaaaa");
    }

    @Test
    void promoReasonsMapToApiErrors() {
        add("g-aaaaaaaaaaaaaaaa", "sea-bass", "small", 1, null, null);
        when(pricing.validateCoupon(any())).thenReturn(new CouponValidation(false, "FRESH5", "RM5 Off", "x", "fixed",
                BigDecimal.TEN, "MIN_SPEND", "Add RM27.60 more to use FRESH5.", new BigDecimal("40"), 3, 0, 3, "2026-12-15"));
        assertThatThrownBy(() -> service.applyPromo("g-aaaaaaaaaaaaaaaa", null, "FRESH5"))
                .satisfies(e -> assertThat(((ApiException) e).reason()).isEqualTo("PROMO_MIN_SPEND"));
        when(pricing.validateCoupon(any())).thenReturn(new CouponValidation(true, "SAVE10", "10% Off. Weekly Saver", "10% off", "percent",
                BigDecimal.TEN, null, "SAVE10 applied. Use 1 of 5.", BigDecimal.ZERO, 5, 0, 5, "2026-12-31"));
        var result = service.applyPromo("g-aaaaaaaaaaaaaaaa", null, "save10");
        assertThat(result.cart().coupon()).isEqualTo("SAVE10");
        assertThat(result.message()).isEqualTo("10% Off. Weekly Saver applied. Use 1 of 5.");
        assertThat(service.removePromo("g-aaaaaaaaaaaaaaaa", null).coupon()).isNull();
    }

    @Test
    void rewardsNeedEnoughPoints() {
        when(loyalty.balances(1L)).thenReturn(new Balances(new BigDecimal("15"), 200, new BigDecimal("0.01"), 500, new BigDecimal("0.5")));
        assertThatThrownBy(() -> service.applyRewards(1L, true, false))
                .satisfies(e -> assertThat(((ApiException) e).reason()).isEqualTo("POINTS_TOO_FEW"));
        add("c-1", "sea-bass", "small", 2, null, null);
        var r = service.applyRewards(1L, false, true);
        assertThat(r.totals().walletAmount()).isEqualByComparingTo("15.00");
        assertThat(r.totals().total()).isEqualByComparingTo("9.80");   // 24.80 − 15 (no delivery method chosen)
        assertThat(r.wallet().balance()).isEqualByComparingTo("15");
    }

    @Test
    void orderPlacedRemovesOrderedLinesOnce() {
        add("c-1", "sea-bass", "small", 2, null, null);
        add("c-1", "wild-grouper", "500g", 1, null, null);
        store.saveMeta("c-1", store.load("c-1").meta().withCoupon("SAVE10"));
        OrderLine ordered = new OrderLine(1, 3L, 4L, "sea-bass", "SB-S", "Sea bass", 2, false, null, new BigDecimal("12.40"),
                BigDecimal.ZERO, new BigDecimal("24.80"), "similar", List.of());
        OrderCreatedEvent e = new OrderCreatedEvent(5L, UUID.randomUUID(), "DM-1", 1L, "c-1", "fpx", "SAVE10", null, null, List.of(ordered), Instant.now());

        service.orderPlaced("evt-1", e);
        assertThat(store.load("c-1").lines()).extracting(l -> l.product()).containsExactly("wild-grouper");
        assertThat(store.load("c-1").meta().couponCode()).isNull();

        add("c-1", "sea-bass", "small", 1, null, null);
        service.orderPlaced("evt-1", e);   // redelivery: no effect
        assertThat(store.load("c-1").lines()).hasSize(2);
    }
}
