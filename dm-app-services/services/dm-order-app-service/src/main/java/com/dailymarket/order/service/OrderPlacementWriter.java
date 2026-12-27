package com.dailymarket.order.service;

import com.dailymarket.order.config.OrderProperties;
import com.dailymarket.order.domain.Actor;
import com.dailymarket.order.domain.CheckoutSaga;
import com.dailymarket.order.domain.EinvoiceRequest;
import com.dailymarket.order.domain.Order;
import com.dailymarket.order.domain.OrderDiscount;
import com.dailymarket.order.domain.OrderFulfillment;
import com.dailymarket.order.domain.OrderFulfillmentHandling;
import com.dailymarket.order.domain.OrderItem;
import com.dailymarket.order.domain.OrderItemOption;
import com.dailymarket.order.domain.OrderStatus;
import com.dailymarket.order.domain.OrderStatusHistory;
import com.dailymarket.order.domain.PaymentStatus;
import com.dailymarket.order.domain.Substitution;
import com.dailymarket.order.dto.CheckoutDtos.AddressInput;
import com.dailymarket.order.service.CheckoutService.PaymentChoice;
import com.dailymarket.order.service.CheckoutService.ResolvedFulfilment;
import com.dailymarket.order.dto.CheckoutDtos.PlaceOrderRequest;
import com.dailymarket.order.repository.CheckoutSagaRepository;
import com.dailymarket.order.repository.EinvoiceRequestRepository;
import com.dailymarket.order.repository.OrderDiscountRepository;
import com.dailymarket.order.repository.OrderFulfillmentHandlingRepository;
import com.dailymarket.order.repository.OrderFulfillmentRepository;
import com.dailymarket.order.repository.OrderItemOptionRepository;
import com.dailymarket.order.repository.OrderItemRepository;
import com.dailymarket.order.repository.OrderRepository;
import com.dailymarket.order.repository.OrderStatusHistoryRepository;
import com.dailymarket.order.service.CheckoutService.ChosenOption;
import com.dailymarket.order.service.CheckoutService.PricedLine;
import com.dailymarket.order.service.CheckoutService.Priced;
import com.dailymarket.order.service.TotalsCalculator.Breakdown;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.OrderEvents;
import com.dailymarket.platform.events.OrderEvents.OrderCreatedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderLine;
import com.dailymarket.platform.events.OrderEvents.OrderLineOption;
import com.dailymarket.platform.events.OrderEvents.OrderTotals;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.dailymarket.platform.security.CurrentUser;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Step 6 of placement: one transaction writes the order and its ORDER_PLACED outbox row. */
@Component
@RequiredArgsConstructor
public class OrderPlacementWriter {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final OrderRepository orders;
    private final OrderItemRepository items;
    private final OrderItemOptionRepository options;
    private final OrderFulfillmentRepository fulfillments;
    private final OrderFulfillmentHandlingRepository handling;
    private final OrderDiscountRepository discounts;
    private final OrderStatusHistoryRepository history;
    private final CheckoutSagaRepository sagas;
    private final EinvoiceRequestRepository einvoices;
    private final OutboxPublisher outbox;
    private final PiiCipher cipher;
    private final OrderProperties props;
    private final OrderLifecycle lifecycle;
    private final Clock clock;

    @Transactional
    public Order write(PlaceOrderRequest r, CurrentUser user, Priced p, String idempotencyKey, PaymentChoice payment) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        Breakdown t = p.totals();
        Substitution defaultSub = Substitution.of(r.substitutionDefault(),
                Substitution.of(p.cart().meta() == null ? null : p.cart().meta().substitutionDefault(), Substitution.SIMILAR));

        Order o = new Order();
        o.setOrderNumber(newOrderNumber());
        o.setCustomerId(user.userId());
        o.setContactName(r.contact().fullName().trim());
        o.setContactEmail(r.contact().email().trim());
        o.setContactPhone(r.contact().phone().trim());
        String lang = LocaleContextHolder.getLocale().getLanguage();
        o.setLanguageCode(Set.of("en", "zh", "ms").contains(lang) ? lang : "en");
        o.setStatus(OrderStatus.ORDERED);
        o.setStatusChangedAt(now);
        o.setPaymentMethod(payment.method());
        o.setPaymentProvider(payment.provider());
        boolean free = t.total().signum() <= 0;
        o.setPaymentStatus(free ? PaymentStatus.PAID : payment.method() == com.dailymarket.order.domain.PaymentMethod.COD ? PaymentStatus.COD_DUE : PaymentStatus.UNPAID);
        if (free) o.setPaidAt(now);
        o.setSubtotalAmount(t.subtotal());
        o.setCouponDiscount(t.couponDiscount());
        o.setCouponCode(t.couponDiscount().signum() > 0 || Boolean.TRUE.equals(p.quote().couponValid()) ? p.quote().couponCode() : null);
        o.setPromotionDiscount(t.promotionDiscount());
        o.setShippingFee(t.shipping());
        o.setShippingDiscount(t.shippingDiscount());
        o.setSstAmount(t.sst());
        o.setPointsRedeemed(t.pointsUsed());
        o.setPointsDiscount(t.pointsAmount());
        o.setWalletAmount(t.walletAmount());
        o.setTotalAmount(t.total());
        o.setWeightHoldAmount(p.weightHold());
        o.setPointsToEarn(p.pointsToEarn());
        o.setSubstitutionPreference(defaultSub);
        o.setCustomerNote(r.note() == null || r.note().isBlank() ? null : r.note().trim());
        o.setPdpaConsent(true);
        o.setMarketingConsent(Boolean.TRUE.equals(r.consent().marketing()));
        o.setQuoteId(parseUuid(p.quote().quoteId()));
        o.setIdempotencyKey(idempotencyKey);
        o.setCartId(p.cartId());
        orders.saveAndFlush(o);

        List<OrderLine> eventLines = new ArrayList<>();
        short lineNo = 0;
        for (PricedLine pl : p.lines()) {
            OrderItem i = new OrderItem();
            i.setOrderId(o.getId());
            i.setLineNumber(lineNo);
            i.setProductId(pl.product().productId());
            i.setVariantId(pl.variant().variantId());
            i.setProductSlug(pl.product().slug());
            i.setSku(firstNonBlank(pl.variant().sku(), pl.cartLine().sku(), pl.product().slug() + "-" + pl.variant().variantId()));
            i.setProductName(pl.product().name());
            i.setVariantLabel(firstNonBlank(pl.variant().label(), pl.variant().code(), "-"));
            i.setImageUrl(pl.product().image());
            i.setQuantity(pl.quantity());
            i.setUnitPrice(pl.unitPrice());
            i.setUnitOptionsPrice(pl.optionsPrice());
            i.setLineTotal(pl.lineTotal());
            i.setWeighed(pl.product().soldByWeight());
            i.setEstimatedGrams(pl.estimatedGrams());
            Substitution sub = Substitution.of(pl.cartLine().substitution(), defaultSub);
            i.setSubstitutionPreference(sub);
            items.save(i);
            Set<String> seen = new HashSet<>();
            List<OrderLineOption> eventOptions = new ArrayList<>();
            for (ChosenOption ch : pl.options()) {
                if (!seen.add(ch.groupCode() + "/" + ch.choiceCode())) continue;
                OrderItemOption opt = new OrderItemOption();
                opt.setOrderItemId(i.getId());
                opt.setGroupCode(ch.groupCode());
                opt.setChoiceCode(ch.choiceCode());
                opt.setName(ch.name());
                opt.setPrice(ch.price());
                options.save(opt);
                eventOptions.add(new OrderLineOption(ch.groupCode(), ch.choiceCode(), ch.price()));
            }
            eventLines.add(new OrderLine(lineNo, i.getProductId(), i.getVariantId(), i.getProductSlug(), i.getSku(),
                    i.getProductName(), i.getQuantity(), i.isWeighed(), i.getEstimatedGrams(), i.getUnitPrice(),
                    i.getUnitOptionsPrice(), i.getLineTotal(), sub.dbValue(), eventOptions));
            lineNo++;
        }

        ResolvedFulfilment fi = p.fulfilment();
        OrderFulfillment f = new OrderFulfillment();
        f.setOrderId(o.getId());
        f.setFulfillmentType(fi.type());
        f.setDeliveryMethod(fi.method());
        f.setZoneCode(fi.zoneId());
        f.setDeliveryDate(fi.date());
        f.setSlotLabel(fi.slot());
        AddressInput a = fi.address();
        if (a != null && !fi.pickup()) {
            f.setRecipientName(a.fullName());
            f.setRecipientPhone(a.phone());
            f.setAddressLine1(a.line1());
            f.setAddressLine2(a.line2());
            f.setCity(a.city());
            f.setState(a.state());
            f.setPostcode(a.postcode());
        }
        f.setDeliveryNotes(fi.notes());
        f.setPickupStoreCode(fi.storeId());
        fulfillments.save(f);
        new HashSet<>(fi.handling()).forEach(code -> handling.save(new OrderFulfillmentHandling(o.getId(), code)));

        Set<String> codes = new HashSet<>();
        p.quote().promotions().stream()
                .filter(x -> x.amount() != null && x.amount().signum() > 0 && x.id() != null && codes.add(x.id().toLowerCase()))
                .forEach(x -> discounts.save(OrderDiscount.of(o.getId(), "promotion", x.id(), x.name() == null ? x.id() : x.name(), Money.of(x.amount()))));
        if (o.getCouponCode() != null && t.couponDiscount().signum() > 0) {
            discounts.save(OrderDiscount.of(o.getId(), "coupon", o.getCouponCode(), o.getCouponCode(), t.couponDiscount()));
        }

        CheckoutSaga saga = new CheckoutSaga();
        saga.setOrderId(o.getId());
        saga.setCurrentStep(CheckoutSaga.STEP_AWAITING_PAYMENT);
        saga.setDeadlineAt(now.plusMinutes(props.sagaTimeoutMinutes()));
        sagas.save(saga);

        history.save(OrderStatusHistory.of(o.getId(), null, OrderStatus.ORDERED, Actor.customer(user), null));

        if (r.einvoice() != null) {
            EinvoiceRequest e = new EinvoiceRequest();
            e.setOrderId(o.getId());
            e.setBuyerName(r.einvoice().name().trim());
            e.setTinEncrypted(cipher.encrypt(r.einvoice().tin().trim().toUpperCase()));
            e.setIdNumberEncrypted(cipher.encrypt(r.einvoice().idNo() == null ? "" : r.einvoice().idNo().trim()));   // optional
            e.setBuyerEmail(r.einvoice().email().trim());
            e.setBillingAddress(r.einvoice().address() == null ? "" : r.einvoice().address().trim());           // optional
            einvoices.save(e);
        }

        outbox.publish(OrderLifecycle.AGGREGATE, o.getId(), EventTypes.ORDER_PLACED, new OrderCreatedEvent(
                o.getId(), o.publicId(), o.getOrderNumber(), o.getCustomerId(), p.cartId(), o.getPaymentMethod().dbValue(),
                o.getCouponCode(),
                new OrderTotals(t.subtotal(), t.couponDiscount(), t.promotionDiscount(), t.shipping(), t.sst(), t.pointsUsed(),
                        t.pointsAmount(), t.walletAmount(), t.total(), p.weightHold(), p.pointsToEarn()),
                new OrderEvents.Fulfilment(fi.type(), fi.method(), fi.date(), fi.slot(), p.fee().zoneId(), null,
                        a == null ? null : a.postcode()),
                eventLines, now.toInstant()));
        if (free) {
            // nothing to pay (points / wallet covered it): confirmed straight away, like the prototype
            lifecycle.move(o, OrderStatus.CONFIRMED, Actor.SYSTEM, "Paid with points / wallet");
        }
        return o;
    }

    /** "DM-" + 8 random digits; the UNIQUE constraint is the final guard (409 RETRY, mapped in application.yml). */
    private String newOrderNumber() {
        for (int i = 0; i < 5; i++) {
            String n = "DM-" + (10_000_000 + RANDOM.nextInt(90_000_000));
            if (orders.findByOrderNumber(n).isEmpty()) return n;
        }
        return "DM-" + System.currentTimeMillis();
    }

    private static UUID parseUuid(String s) {
        try {
            return s == null ? null : UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) if (v != null && !v.isBlank()) return v;
        return null;
    }
}
