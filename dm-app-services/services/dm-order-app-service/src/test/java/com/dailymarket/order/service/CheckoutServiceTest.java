package com.dailymarket.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.dailymarket.order.client.CartClient;
import com.dailymarket.order.client.CartClient.CartLine;
import com.dailymarket.order.client.CartClient.CartSnapshot;
import com.dailymarket.order.client.CartClient.LineProduct;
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
import com.dailymarket.order.client.LoyaltyClient;
import com.dailymarket.order.client.PaymentClient;
import com.dailymarket.order.client.PricingClient;
import com.dailymarket.order.client.PricingClient.QuoteRequest;
import com.dailymarket.order.client.PricingClient.QuoteResponse;
import com.dailymarket.order.config.OrderProperties;
import com.dailymarket.order.domain.Order;
import com.dailymarket.order.domain.PaymentMethod;
import com.dailymarket.order.domain.PaymentStatus;
import com.dailymarket.order.dto.CheckoutDtos.AddressInput;
import com.dailymarket.order.dto.CheckoutDtos.ConsentInput;
import com.dailymarket.order.dto.CheckoutDtos.ContactInput;
import com.dailymarket.order.dto.CheckoutDtos.FulfilmentInput;
import com.dailymarket.order.dto.CheckoutDtos.PaymentInput;
import com.dailymarket.order.dto.CheckoutDtos.PlaceOrderRequest;
import com.dailymarket.order.dto.CheckoutDtos.PlaceOrderResponse;
import com.dailymarket.order.dto.CheckoutDtos.ValidateCheckoutResponse;
import com.dailymarket.order.dto.OrderDtos.OrderView;
import com.dailymarket.order.dto.OrderDtos.PaymentInfo;
import com.dailymarket.order.repository.OrderRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.security.CurrentUser;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** checkout.validate / orders.create with every dependency mocked: the prototype's rules and messages. */
class CheckoutServiceTest {

    private final CartClient cart = mock(CartClient.class);
    private final CatalogClient catalog = mock(CatalogClient.class);
    private final DeliveryClient delivery = mock(DeliveryClient.class);
    private final LoyaltyClient loyalty = mock(LoyaltyClient.class);
    private final PricingClient pricing = mock(PricingClient.class);
    private final InventoryClient inventory = mock(InventoryClient.class);
    private final PaymentClient payments = mock(PaymentClient.class);
    private final CustomerClient customers = mock(CustomerClient.class);
    private final OrderRepository orders = mock(OrderRepository.class);
    private final OrderPlacementWriter writer = mock(OrderPlacementWriter.class);
    private final OrderViewAssembler views = mock(OrderViewAssembler.class);
    private final PiiCipher cipher = mock(PiiCipher.class);
    private final OrderProperties props = new OrderProperties(new BigDecimal("300.00"), new BigDecimal("0.10"), 1, 15, "k", Map.of());
    /** 2026-11-28 10:00 in Kuala Lumpur. */
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-28T02:00:00Z"), ZoneOffset.UTC);
    private final CheckoutService service = new CheckoutService(cart, catalog, delivery, loyalty, pricing, inventory,
            payments, customers, orders, writer, views, cipher, props, clock);

    private final CurrentUser john = new CurrentUser(1L, null, "John Daily", Set.of("CUSTOMER"), Set.of());

    private static BigDecimal m(String v) {
        return new BigDecimal(v);
    }

    private static CartLine line(String key, long productId, String slug, String unitPrice) {
        return new CartLine(key, productId, productId, slug, "SKU-" + productId, 1, true, m(unitPrice), m("6.00"), m(unitPrice),
                true, 500, "similar", "Fillet", List.of("Vacuum Pack"), new LineProduct(slug, "Wild Grouper", null, "500 g"));
    }

    private static ProductSnapshot product(long id, String slug, String name) {
        return new ProductSnapshot(id, slug, name, null, "fish", "whole-fish", true, true,
                List.of(new Variant(id, "500g", "500 g", 500, m("39.00"), null, "WG-500", null)),
                List.of(new OptionGroup("cutting", "Cutting", "single", List.of(new Choice("fillet", "Fillet", m("6.00")))),
                        new OptionGroup("packaging", "Packaging", "multi", List.of(new Choice("vacuum-pack", "Vacuum Pack", m("0"))))));
    }

    private static FulfilmentInput delivery(String method, String date, String slot) {
        return new FulfilmentInput("delivery", method, date, slot, null,
                new AddressInput(null, null, null, "D10, Daily Residences", null, "Kuala Lumpur", "Kuala Lumpur", "50480"),
                null, List.of(), null);
    }

    private static PlaceOrderRequest request(FulfilmentInput f, PaymentInput pay, boolean pdpa, BigDecimal expected) {
        return new PlaceOrderRequest(f, new ContactInput("John Daily", "john@example.com", "0102486720"), null, null, null,
                "similar", pay, null, null, null, new ConsentInput(pdpa, false), "idem-1", expected);
    }

    private static PlaceOrderRequest request(boolean pdpa) {
        return request(delivery("standard", null, null), new PaymentInput("fpx", "Maybank2u", null, null, null), pdpa, null);
    }

    private static OrderView viewWith(String paymentStatus) {
        return OrderView.builder().id("DM-12345678").payment(new PaymentInfo(paymentStatus, "x", null)).build();
    }

    private void quote(String total) {
        when(pricing.quote(any())).thenReturn(new QuoteResponse("b9f6a1c2-3d4e-4f50-8a1b-2c3d4e5f6071", m("45.00"), m("0"),
                List.of(), m("0"), m(total).subtract(m("45.00")), m("0"), m("0"), 0, m("0"), m("0"), m(total), null, null, null));
    }

    @BeforeEach
    void happyDependencies() {
        when(cart.get("c-1")).thenReturn(new CartSnapshot("c-1", 1L, List.of(line("k1", 1, "wild-grouper", "45.00")), null, null, Map.of()));
        when(catalog.snapshot(any())).thenReturn(List.of(product(1, "wild-grouper", "Wild Grouper")));
        when(delivery.fee(any())).thenReturn(new FeeResponse(m("8.00"), m("168"), true, true, 1L, null));
        quote("53.00");
        when(inventory.availability(any())).thenReturn(List.of(new Availability(1L, 1L, "each", m("10"), true, false)));
        when(orders.findByIdempotencyKey(anyString())).thenReturn(Optional.empty());
        when(customers.customer(any())).thenReturn(Optional.empty());
        Order placed = new Order();
        placed.setOrderNumber("DM-12345678");
        placed.setTotalAmount(m("53.00"));
        placed.setPaymentStatus(PaymentStatus.UNPAID);
        when(writer.write(any(), any(), any(), any(), any())).thenReturn(placed);
        when(views.view(any(), anyBoolean())).thenReturn(viewWith("unpaid"));
    }

    private static String reason(Throwable e) {
        return ((ApiException) e).reason();
    }

    @Test
    void placesTheOrderOnPricingsTotalsAndSendsTheShopperToPay() {
        PlaceOrderResponse res = service.place(request(true), john, null, null);

        assertThat(res.order().id()).isEqualTo("DM-12345678");
        assertThat(res.next()).isEqualTo("pay");
        assertThat(res.payment().next()).isEqualTo("redirect");
        ArgumentCaptor<CheckoutService.Priced> priced = ArgumentCaptor.forClass(CheckoutService.Priced.class);
        ArgumentCaptor<CheckoutService.PaymentChoice> choice = ArgumentCaptor.forClass(CheckoutService.PaymentChoice.class);
        verify(writer).write(any(), eq(john), priced.capture(), eq("idem-1"), choice.capture());
        CheckoutService.Priced p = priced.getValue();
        assertThat(p.cartId()).isEqualTo("c-1");
        assertThat(p.totals().total()).isEqualByComparingTo("53.00");
        assertThat(p.weightHold()).isEqualByComparingTo("4.50");
        assertThat(p.pointsToEarn()).isEqualTo(53);
        assertThat(p.lines().getFirst().options()).extracting(CheckoutService.ChosenOption::groupCode).containsExactly("cutting", "packaging");
        assertThat(choice.getValue()).isEqualTo(new CheckoutService.PaymentChoice(PaymentMethod.FPX, "Maybank2u"));
        ArgumentCaptor<QuoteRequest> q = ArgumentCaptor.forClass(QuoteRequest.class);
        verify(pricing).quote(q.capture());
        assertThat(q.getValue().persist()).isTrue();
        verifyNoInteractions(loyalty);
        verify(payments, never()).start(any());   // online payments are started by the storefront
    }

    @Test
    void normalDeliveryNeverGetsAMadeUpSlotAndExpressIsToday() {
        service.place(request(delivery("standard", "2026-12-01", "9 am – 1 pm"), new PaymentInput("fpx", "Maybank2u", null, null, null), true, null), john, null, null);
        ArgumentCaptor<FeeRequest> fee = ArgumentCaptor.forClass(FeeRequest.class);
        verify(delivery).fee(fee.capture());
        assertThat(fee.getValue().date()).isNull();
        assertThat(fee.getValue().slotCode()).isNull();
        ArgumentCaptor<CheckoutService.Priced> priced = ArgumentCaptor.forClass(CheckoutService.Priced.class);
        verify(writer).write(any(), any(), priced.capture(), any(), any());
        assertThat(priced.getValue().fulfilment().slot()).isNull();

        ValidateCheckoutResponse v = service.validate(request(delivery("express", null, "x"), null, true, null).asValidation(), john, null);
        assertThat(v.fulfilment().date()).isEqualTo(LocalDate.of(2026, 11, 28));
        assertThat(v.fulfilment().slot()).isNull();
    }

    @Test
    void unavailableMethodUsesThePrototypesMessage() {
        when(delivery.fee(any())).thenReturn(new FeeResponse(null, null, false, false, 1L, "EXPRESS_CUTOFF"));
        assertThatThrownBy(() -> service.validate(request(delivery("express", null, null), null, true, null).asValidation(), john, null))
                .satisfies(e -> assertThat(reason(e)).isEqualTo("METHOD_UNAVAILABLE"))
                .hasMessage("Express Delivery is not available for 50480.");
        when(delivery.fee(any())).thenReturn(new FeeResponse(null, null, false, false, null, "OUT_OF_AREA"));
        assertThatThrownBy(() -> service.validate(request(true).asValidation(), john, null))
                .satisfies(e -> assertThat(reason(e)).isEqualTo("OUT_OF_AREA"));
    }

    @Test
    void scheduledNeedsADateAndAFreeSlot() {
        assertThatThrownBy(() -> service.validate(request(delivery("scheduled", null, null), null, true, null).asValidation(), john, null))
                .satisfies(e -> assertThat(reason(e)).isEqualTo("DATE_UNAVAILABLE"))
                .hasMessage("Choose an available date for Scheduled Delivery.");
        when(delivery.fee(any())).thenReturn(new FeeResponse(m("14"), null, true, false, 1L, "SLOT_FULL"));
        assertThatThrownBy(() -> service.validate(request(delivery("scheduled", "2026-11-30", "Morning"), null, true, null).asValidation(), john, null))
                .satisfies(e -> assertThat(reason(e)).isEqualTo("SLOT_FULL"))
                .hasMessage("Choose an available time slot for Scheduled Delivery.");
    }

    @Test
    void contactFieldsUseTheFormsKeysAndMessages() {
        PlaceOrderRequest bad = new PlaceOrderRequest(delivery("standard", null, null), new ContactInput(" ", "nope", "12"),
                null, null, null, null, new PaymentInput("fpx", "Maybank2u", null, null, null), null, null, null,
                new ConsentInput(true, false), null, null);
        assertThatThrownBy(() -> service.place(bad, john, null, null))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fields())
                        .containsEntry("contact.fullName", "Full name is required.")
                        .containsEntry("contact.email", "Email is required or invalid.")
                        .containsEntry("contact.phone", "Phone number is required or invalid."));
        verifyNoInteractions(cart, pricing);
    }

    @Test
    void validateDoesntCheckStockButPlacingListsEveryShortItem() {
        when(cart.get("c-1")).thenReturn(new CartSnapshot("c-1", 1L, List.of(line("k1", 1, "wild-grouper", "45.00"),
                line("k2", 2, "tiger-prawns", "45.00")), null, null, Map.of()));
        when(catalog.snapshot(any())).thenReturn(List.of(product(1, "wild-grouper", "Wild Grouper"), product(2, "tiger-prawns", "Tiger Prawns")));
        when(pricing.quote(any())).thenReturn(new QuoteResponse(null, m("90.00"), m("0"), List.of(), m("0"), m("8.00"),
                m("0"), m("0"), 0, m("0"), m("0"), m("98.00"), null, null, null));
        when(inventory.availability(any())).thenReturn(List.of(new Availability(1L, 1L, "each", m("0"), false, true),
                new Availability(2L, 2L, "each", m("0"), true, true)));

        service.validate(request(true).asValidation(), john, null);
        verifyNoInteractions(inventory);

        assertThatThrownBy(() -> service.place(request(true), john, null, null))
                .satisfies(e -> assertThat(reason(e)).isEqualTo("OUT_OF_STOCK"))
                .hasMessage("Wild Grouper (500 g): now out of stock. Update your cart. Tiger Prawns (500 g): now out of stock. Update your cart.");
        verify(writer, never()).write(any(), any(), any(), any(), any());
    }

    @Test
    void expectedTotalMismatchIsPriceChanged() {
        assertThatThrownBy(() -> service.place(request(delivery("standard", null, null),
                        new PaymentInput("fpx", "Maybank2u", null, null, null), true, m("50.00")), john, null, null))
                .satisfies(e -> assertThat(reason(e)).isEqualTo("PRICE_CHANGED"))
                .hasMessage("Prices changed since you reviewed your order. The new total is RM53.00.");
    }

    @Test
    void pricingDownMeans503AndNoOrder() {
        when(pricing.quote(any())).thenThrow(ApiException.unavailable("Pricing"));
        assertThatThrownBy(() -> service.place(request(true), john, null, null))
                .satisfies(e -> assertThat(((ApiException) e).code().status().value()).isEqualTo(503));
        verify(writer, never()).write(any(), any(), any(), any(), any());
    }

    @Test
    void staleCartPriceIsRefused() {
        when(cart.get("c-1")).thenReturn(new CartSnapshot("c-1", 1L, List.of(line("k1", 1, "wild-grouper", "41.00")), null, null, Map.of()));
        assertThatThrownBy(() -> service.place(request(true), john, null, null))
                .satisfies(e -> assertThat(reason(e)).isEqualTo("PRICE_CHANGED"));
        verifyNoInteractions(pricing);
    }

    @Test
    void pdpaConsentIsRequiredBeforeAnythingElse() {
        assertThatThrownBy(() -> service.place(request(false), john, null, null))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.reason()).isEqualTo("CONSENT_REQUIRED");
                    assertThat(e.fields()).containsKey("consent.pdpa");
                });
        verifyNoInteractions(cart, pricing, writer);
    }

    @Test
    void staffCantPlaceOrders() {
        CurrentUser staff = new CurrentUser(9001L, null, "Kumar", Set.of("ADMIN"), Set.of("*"));
        assertThatThrownBy(() -> service.validate(request(true).asValidation(), staff, null))
                .satisfies(e -> assertThat(((ApiException) e).code().status().value()).isEqualTo(403));
    }

    @Test
    void guestsNeedACartId() {
        assertThatThrownBy(() -> service.place(request(true), CurrentUser.anonymous(), null, null))
                .satisfies(e -> assertThat(reason(e)).isEqualTo("CART_REQUIRED"));
    }

    @Test
    void codLimitAndPickupAreRefused() {
        quote("345.00");
        assertThatThrownBy(() -> service.place(request(delivery("standard", null, null), new PaymentInput("cod", null, null, null, null), true, null), john, null, null))
                .satisfies(e -> assertThat(reason(e)).isEqualTo("COD_LIMIT"))
                .hasMessage("Cash on delivery is for orders up to RM300.");
        verify(writer, never()).write(any(), any(), any(), any(), any());
    }

    @Test
    void codOrderIsDoneAndRecordedWithPaymentService() {
        Order placed = new Order();
        placed.setOrderNumber("DM-12345678");
        placed.setPaymentStatus(PaymentStatus.COD_DUE);
        when(writer.write(any(), any(), any(), any(), any())).thenReturn(placed);
        when(views.view(any(), anyBoolean())).thenReturn(viewWith("cod_due"));

        PlaceOrderResponse res = service.place(request(delivery("standard", null, null), new PaymentInput("cod", null, null, null, null), true, null), john, null, null);

        assertThat(res.next()).isEqualTo("done");
        assertThat(res.payment().next()).isEqualTo("none");
        verify(payments).start(Map.of("orderId", "DM-12345678", "method", "cod"));
    }

    @Test
    void unknownBankOrSavedCardIsAFieldError() {
        assertThatThrownBy(() -> service.place(request(delivery("standard", null, null), new PaymentInput("fpx", "Bank of Mars", null, null, null), true, null), john, null, null))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fields()).containsEntry("payment.bank", "Choose your bank."));
        when(customers.cards()).thenReturn(List.of(new CustomerClient.Card("card_1", "Visa", "4242", "08/28")));
        assertThatThrownBy(() -> service.place(request(delivery("standard", null, null), new PaymentInput("card", null, null, "card_9", null), true, null), john, null, null))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fields()).containsEntry("payment.cardId", "That saved card is no longer available."));
        service.place(request(delivery("standard", null, null), new PaymentInput("card", null, null, "card_1", null), true, null), john, null, null);
        verify(writer).write(any(), any(), any(), any(), eq(new CheckoutService.PaymentChoice(PaymentMethod.CARD, "Visa •••• 4242")));
    }

    @Test
    void aRetriedPlaceOrderReturnsTheFirstOrder() {
        Order first = new Order();
        first.setOrderNumber("DM-12345678");
        first.setCustomerId(1L);
        when(orders.findByIdempotencyKey("idem-1")).thenReturn(Optional.of(first));

        PlaceOrderResponse res = service.place(request(true), john, null, "idem-1");

        assertThat(res.order().id()).isEqualTo("DM-12345678");
        verifyNoInteractions(cart, pricing);
        verify(writer, never()).write(any(), any(), any(), any(), any());
    }

    @Test
    void savedAddressComesFromTheAddressBook() {
        when(customers.addresses()).thenReturn(List.of(new CustomerClient.Address("home", "My Home", "John Daily", "0102486720",
                "D10", null, "Kuala Lumpur", "Kuala Lumpur", "50480", true, null)));
        FulfilmentInput saved = new FulfilmentInput("delivery", "standard", null, null, "home", null, null, null, null);
        ValidateCheckoutResponse v = service.validate(request(saved, null, true, null).asValidation(), john, null);
        assertThat(v.fulfilment().address().id()).isEqualTo("home");
        assertThat(v.fulfilment().address().postcode()).isEqualTo("50480");

        FulfilmentInput unknown = new FulfilmentInput("delivery", "standard", null, null, "office", null, null, null, null);
        assertThatThrownBy(() -> service.validate(request(unknown, null, true, null).asValidation(), john, null))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fields()).containsEntry("addressId", "Choose one of your saved addresses."));
    }
}
