package com.dailymarket.order.dto;

import com.dailymarket.order.dto.OrderDtos.FulfilmentView;
import com.dailymarket.order.dto.OrderDtos.OrderView;
import com.dailymarket.order.dto.OrderDtos.TotalsView;
import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * checkout.validate and orders.create, exactly as the storefront sends them (dm-app-web/src/features/checkout).
 * Field checks are done by {@link com.dailymarket.order.service.CheckoutValidator} so the error keys and messages
 * match the checkout form ("contact.email": "Email is required or invalid.", "pickup.storeId"...), which bean
 * validation on nested records can't produce.
 */
public final class CheckoutDtos {
    private CheckoutDtos() {}

    /** A typed delivery address (guest, or a customer not using a saved one). */
    public record AddressInput(String label, String fullName, String phone, String line1, String line2, String city,
                               String state, String postcode) {}

    /**
     * {@code type} delivery | pickup; {@code method} standard | express | scheduled | special | pickup.
     * {@code date} / {@code slot} only matter for scheduled, special and pickup: Normal and Express never get a
     * made-up slot. {@code addressId} = a saved address (customers); {@code storeId} = the pick-up store.
     */
    public record FulfilmentInput(String type, String method, String date, String slot, String addressId,
                                  AddressInput address, @JsonAlias("pickupStore") String storeId, List<String> handling,
                                  @Size(max = 500) String notes) {

        public List<String> handlingOrEmpty() {
            return handling == null ? List.of() : handling;
        }

        public boolean pickup() {
            return "pickup".equals(type);
        }
    }

    public record ContactInput(String fullName, String email, String phone) {}

    /** {@code type} fpx | card | ewallet | cod; {@code cardId} a saved card ("new" = enter one at iPay88). */
    public record PaymentInput(String type, String bank, String wallet, String cardId, String card) {}

    public record EinvoiceInput(String name, String tin, String idNo, String email, String address, Boolean saveProfile) {}

    public record ConsentInput(Boolean pdpa, Boolean marketing) {}

    public record ValidateCheckoutRequest(FulfilmentInput fulfilment, ContactInput contact, @Size(max = 500) String note,
                                          String coupon, List<String> lineKeys, Boolean usePoints, Boolean useWallet) {}

    public record PlaceOrderRequest(
            FulfilmentInput fulfilment, ContactInput contact, @Size(max = 500) String note, String coupon,
            List<String> lineKeys, String substitutionDefault, PaymentInput payment, Boolean usePoints,
            Boolean useWallet, EinvoiceInput einvoice, ConsentInput consent, @Size(max = 100) String idempotencyKey,
            BigDecimal expectedTotal) {

        public ValidateCheckoutRequest asValidation() {
            return new ValidateCheckoutRequest(fulfilment, contact, note, coupon, lineKeys, usePoints, useWallet);
        }
    }

    /** {@code cart}: the cart as dm-cart-app-service returns it (Cart shape). */
    public record ValidateCheckoutResponse(boolean valid, Object cart, FulfilmentView fulfilment,
                                           TotalsView totals, List<String> warnings) {}

    /** {@code next}: pay = continue to iPay88 (the client calls payments.start); done = nothing to pay now. */
    public record PlaceOrderResponse(OrderView order, String next, PaymentNext payment) {}

    public record PaymentNext(String next) {}
}
