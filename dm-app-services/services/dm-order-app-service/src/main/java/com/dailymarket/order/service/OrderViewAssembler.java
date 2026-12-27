package com.dailymarket.order.service;

import com.dailymarket.order.client.CustomerClient;
import com.dailymarket.order.client.DeliveryClient;
import com.dailymarket.order.client.PaymentClient;
import com.dailymarket.order.client.PaymentClient.PaymentSummary;
import com.dailymarket.order.domain.ActorType;
import com.dailymarket.order.domain.EinvoiceRequest;
import com.dailymarket.order.domain.Order;
import com.dailymarket.order.domain.OrderDiscount;
import com.dailymarket.order.domain.OrderFulfillment;
import com.dailymarket.order.domain.OrderItem;
import com.dailymarket.order.domain.OrderStateMachine;
import com.dailymarket.order.domain.OrderStatus;
import com.dailymarket.order.domain.OrderStatusHistory;
import com.dailymarket.order.domain.PaymentMethod;
import com.dailymarket.order.domain.PaymentStatus;
import com.dailymarket.order.dto.InternalOrderDto;
import com.dailymarket.order.dto.OrderDtos.AddressView;
import com.dailymarket.order.dto.OrderDtos.ConsentView;
import com.dailymarket.order.dto.OrderDtos.ContactView;
import com.dailymarket.order.dto.OrderDtos.CustomerRef;
import com.dailymarket.order.dto.OrderDtos.EinvoiceView;
import com.dailymarket.order.dto.OrderDtos.FulfilmentView;
import com.dailymarket.order.dto.OrderDtos.HistoryView;
import com.dailymarket.order.dto.OrderDtos.OrderItemView;
import com.dailymarket.order.dto.OrderDtos.OrderView;
import com.dailymarket.order.dto.OrderDtos.PaymentInfo;
import com.dailymarket.order.dto.OrderDtos.PaymentMethodView;
import com.dailymarket.order.dto.OrderDtos.PromotionView;
import com.dailymarket.order.dto.OrderDtos.RefundView;
import com.dailymarket.order.dto.OrderDtos.StoreView;
import com.dailymarket.order.dto.OrderDtos.TotalsView;
import com.dailymarket.order.dto.OrderDtos.TrackingView;
import com.dailymarket.order.dto.OrderDtos.ZoneView;
import com.dailymarket.order.mapper.OrderMapper;
import com.dailymarket.order.repository.EinvoiceRequestRepository;
import com.dailymarket.order.repository.OrderAdjustmentRepository;
import com.dailymarket.order.repository.OrderDiscountRepository;
import com.dailymarket.order.repository.OrderFulfillmentHandlingRepository;
import com.dailymarket.order.repository.OrderFulfillmentRepository;
import com.dailymarket.order.repository.OrderItemDetailRepository;
import com.dailymarket.order.repository.OrderItemRepository;
import com.dailymarket.order.repository.OrderNoteRepository;
import com.dailymarket.order.repository.OrderRepository;
import com.dailymarket.order.repository.OrderStatusHistoryRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Builds the Order read model (dm-app-web/src/api/types.ts Order; the staff variant is AdminOrder) from the order
 * tables, plus dm-payment-app-service's refunds and dm-delivery-app-service's store names when they answer.
 */
@Component
@RequiredArgsConstructor
public class OrderViewAssembler {

    static final String CARRIER = "DailyMarket Fleet";

    private final OrderRepository orders;
    private final OrderItemRepository items;
    private final OrderItemDetailRepository itemDetails;
    private final OrderFulfillmentRepository fulfillments;
    private final OrderFulfillmentHandlingRepository handling;
    private final OrderStatusHistoryRepository history;
    private final OrderAdjustmentRepository adjustments;
    private final OrderDiscountRepository discounts;
    private final OrderNoteRepository notes;
    private final EinvoiceRequestRepository einvoices;
    private final PaymentClient payments;
    private final DeliveryClient delivery;
    private final CustomerClient customers;
    private final PiiCipher cipher;
    private final OrderMapper mapper;

    public OrderView view(Order o, boolean staff) {
        OrderFulfillment f = fulfillments.findById(o.getId()).orElse(null);
        List<OrderItemView> lines = items(o.getId());
        boolean pickup = f != null && f.isPickup();
        Optional<PaymentSummary> payment = payments.byOrder(o.getId());
        return OrderView.builder()
                .id(o.getOrderNumber())
                .status(o.getStatus().dbValue())
                .statusLabel(staff ? StatusLabels.adminLabel(o.getStatus(), pickup) : StatusLabels.label(o.getStatus(), pickup))
                .customerStatus(customerStatus(o))
                .payment(new PaymentInfo(paymentStatus(o.getPaymentStatus()), OrderLabels.payment(o.getPaymentMethod(), o.getPaymentProvider()), o.getPaidAt()))
                .paymentMethod(paymentMethod(o))
                .createdAt(o.getCreatedAt())
                .items(lines)
                .totals(totals(o, lines))
                .coupon(o.getCouponCode())
                .fulfilment(fulfilment(o, f))
                .contact(new ContactView(o.getContactName(), o.getContactEmail(), o.getContactPhone()))
                .tracking(tracking(o, pickup))
                .canCancel(OrderStateMachine.customerCanCancel(o.getStatus()))
                .hold(o.getWeightHoldAmount())
                .holdReleased(o.isHoldReleased())
                .pointsToEarn(o.getPointsToEarn())
                .pointsCredited(o.getStatus() == OrderStatus.DELIVERED ? o.getPointsToEarn() : 0)
                .einvoice(einvoices.findByOrderId(o.getId()).map(e -> einvoice(e, staff)).orElse(null))
                .adjustments(adjustments.findByOrderIdOrderByCreatedAtAscIdAsc(o.getId()).stream().map(mapper::toAdjustment).toList())
                .refunds(payment.map(p -> p.refunds().stream()
                        .map(r -> new RefundView(r.id(), r.amount(), r.to(), r.reason(), r.at(), r.status())).toList()).orElse(List.of()))
                .notes(staff ? notes.findByOrderIdOrderByCreatedAtAscIdAsc(o.getId()).stream().map(mapper::toNote).toList() : List.of())
                .consent(new ConsentView(o.isPdpaConsent(), o.isMarketingConsent()))
                .history(history(o.getId(), staff))
                .finalTotal(o.getFinalAmount())
                .cancelReason(o.getCancelReason())
                .customer(staff ? customer(o) : null)
                .customerNotes(staff ? List.of() : null)
                .build();
    }

    public List<OrderItemView> items(Long orderId) {
        return mapper.toItems(itemDetails.findByOrderIdOrderByLineNumber(orderId));
    }

    /** history.by: customer / staff / system / driver; staff see the staff member's name. */
    public List<HistoryView> history(Long orderId, boolean staff) {
        return history.findByOrderIdOrderByCreatedAtAscIdAsc(orderId).stream().map(h -> historyView(h, staff)).toList();
    }

    static HistoryView historyView(OrderStatusHistory h, boolean staff) {
        String by = h.getActorType().dbValue();
        if (staff && h.getActorType() == ActorType.STAFF && h.getActorName() != null) by = h.getActorName();
        return new HistoryView(h.getToStatus().dbValue(), h.getCreatedAt(), by, h.getNote());
    }

    public TrackingView tracking(Order o, boolean pickup) {
        return new TrackingView(OrderLabels.trackingNumber(o.getOrderNumber()), CARRIER, null,
                pickup ? OrderLabels.collectionCode(o.getOrderNumber()) : null);
    }

    public InternalOrderDto internal(Order o) {
        OrderFulfillment f = fulfillments.findById(o.getId()).orElse(null);
        List<OrderItem> lines = items.findByOrderIdOrderByLineNumber(o.getId());
        OffsetDateTime deliveredAt = o.getStatus() == OrderStatus.DELIVERED
                ? history.findByOrderIdOrderByCreatedAtAscIdAsc(o.getId()).stream()
                    .filter(h -> h.getToStatus() == OrderStatus.DELIVERED).map(h -> h.getCreatedAt()).reduce((a, b) -> b).orElse(o.getStatusChangedAt())
                : null;
        return new InternalOrderDto(o.getId(), o.publicId(), o.getOrderNumber(), o.getCustomerId(), o.getStatus().dbValue(),
                o.getCreatedAt(), deliveredAt, o.getPaymentMethod().dbValue(), o.getTotalAmount(),
                f == null ? null : new InternalOrderDto.Fulfilment(f.getFulfillmentType(), f.getDeliveryMethod(),
                        f.getDeliveryDate(), f.getSlotLabel(), f.getPostcode()),
                lines.stream().map(i -> new InternalOrderDto.Item(i.getId(), i.getProductId(), i.getVariantId(),
                        i.getProductName(), i.getQuantity(), i.getLineTotal(), i.getFinalLineTotal(), i.getProductSlug(),
                        i.getVariantLabel())).toList(),
                o.getWeightHoldAmount(), o.getFinalAmount(), o.amountDue(), o.getPaymentStatus().dbValue(),
                o.getContactEmail(), o.getContactPhone(),
                new InternalOrderDto.Contact(o.getContactName(), o.getContactEmail(), o.getContactPhone()),
                o.getPaymentProvider(),
                history.findByOrderIdOrderByCreatedAtAscIdAsc(o.getId()).stream()
                        .map(h -> new InternalOrderDto.History(h.getToStatus().dbValue(), h.getCreatedAt(), h.getActorType().dbValue(), h.getNote()))
                        .toList(),
                f == null || f.isPickup() ? null : new InternalOrderDto.Address(f.getRecipientName(), f.getRecipientPhone(),
                        f.getAddressLine1(), f.getAddressLine2(), f.getCity(), f.getPostcode()),
                payments.byOrder(o.getId()).map(p -> p.refunds().stream()
                        .map(r -> new InternalOrderDto.Refund(r.amount(), r.status(), r.to(), r.at())).toList()).orElse(List.of()),
                f != null && f.isPickup() ? f.getPickupStoreCode() : null,
                o.getCartId());
    }

    private TotalsView totals(Order o, List<OrderItemView> lines) {
        List<OrderDiscount> ds = discounts.findByOrderIdOrderById(o.getId());
        BigDecimal taxRate = o.getSstAmount().signum() > 0 ? new BigDecimal("0.05") : BigDecimal.ZERO;
        return TotalsView.builder()
                .itemCount(lines.stream().mapToInt(OrderItemView::qty).sum())
                .subtotal(o.getSubtotalAmount())
                .discount(o.getCouponDiscount())
                .promotions(ds.stream().filter(d -> "promotion".equals(d.getSource()))
                        .map(d -> new PromotionView(d.getReferenceCode(), d.getName(), d.getAmount())).toList())
                .promoTotal(o.getPromotionDiscount())
                .shipping(o.getShippingFee().subtract(o.getShippingDiscount()))
                .shippingSaved(o.getShippingDiscount())
                .sst(o.getSstAmount())
                .taxRate(taxRate)
                .pointsUsed(o.getPointsRedeemed())
                .pointsAmount(o.getPointsDiscount())
                .walletAmount(o.getWalletAmount())
                .total(o.getTotalAmount())
                .weightHold(o.getWeightHoldAmount())
                .pointsToEarn(o.getPointsToEarn())
                .finalTotal(o.getFinalAmount())
                .currency("MYR")
                .build();
    }

    private FulfilmentView fulfilment(Order o, OrderFulfillment f) {
        if (f == null) return null;
        ZoneView zone = f.getZoneCode() == null ? null : new ZoneView(f.getZoneCode(), null);
        AddressView address = f.isPickup() ? null : new AddressView("delivery", null, f.getRecipientName(), f.getRecipientPhone(),
                f.getAddressLine1(), f.getAddressLine2(), f.getCity(), f.getState(), f.getPostcode(), zone);
        StoreView store = null;
        if (f.isPickup() && f.getPickupStoreCode() != null) {
            String code = f.getPickupStoreCode();
            store = delivery.pickupStores().stream().filter(s -> code.equalsIgnoreCase(s.id())).findFirst()
                    .map(s -> new StoreView(s.id(), s.name(), s.address(), s.hours()))
                    .orElse(new StoreView(code, code, null, null));
        }
        return new FulfilmentView(f.getFulfillmentType(), f.getDeliveryMethod(), f.getDeliveryDate(), f.getSlotLabel(),
                address, store, zone, handling.findByOrderId(o.getId()).stream().map(h -> h.getHandlingCode()).toList(),
                CheckoutService.joinNotes(o.getCustomerNote(), f.getDeliveryNotes()));
    }

    /** Staff see the full TIN / ID number (to issue the e-Invoice); customers see them masked. */
    public EinvoiceView einvoice(EinvoiceRequest e, boolean staff) {
        String tin = cipher.decrypt(e.getTinEncrypted());
        String idNo = cipher.decrypt(e.getIdNumberEncrypted());
        if (idNo != null && idNo.isBlank()) idNo = null;
        String status = switch (e.getStatus()) {
            case "submitted" -> "requested";
            case "cancelled" -> "rejected";
            default -> e.getStatus();
        };
        String address = e.getBillingAddress() == null || e.getBillingAddress().isBlank() ? null : e.getBillingAddress();
        return new EinvoiceView(e.getBuyerName(), staff ? tin : PiiCipher.mask(tin), staff ? idNo : PiiCipher.mask(idNo),
                e.getBuyerEmail(), address, status, e.getUin(), e.getIssuedAt());
    }

    private CustomerRef customer(Order o) {
        if (o.getCustomerId() == null) return null;
        long count = orders.countByCustomerId(o.getCustomerId());
        Optional<CustomerClient.Customer> c = customers.customer(o.getCustomerId());
        return new CustomerRef(String.valueOf(o.getCustomerId()),
                c.map(CustomerClient.Customer::fullName).orElse(o.getContactName()),
                c.map(CustomerClient.Customer::email).orElse(o.getContactEmail()),
                c.map(CustomerClient.Customer::phone).orElse(o.getContactPhone()),
                count, c.map(CustomerClient.Customer::blocked).orElse(false));
    }

    static PaymentMethodView paymentMethod(Order o) {
        String p = o.getPaymentProvider();
        return switch (o.getPaymentMethod()) {
            case FPX -> new PaymentMethodView("fpx", p, null, null);
            case CARD -> new PaymentMethodView("card", null, p == null ? "new" : p, null);
            case EWALLET -> new PaymentMethodView("ewallet", null, null, p);
            case COD -> new PaymentMethodView("cod", null, null, null);
        };
    }

    /** API payment status: cash collected by the driver counts as paid. */
    static String paymentStatus(PaymentStatus s) {
        return s == PaymentStatus.COD_COLLECTED ? "paid" : s.dbValue();
    }

    /** The order_summaries.customer_status rule. */
    static String customerStatus(Order o) {
        return switch (o.getStatus()) {
            case CANCELED -> "canceled";
            case DELIVERED -> "delivered";
            case IN_TRANSIT -> "shipping";
            default -> (o.getPaymentStatus() == PaymentStatus.UNPAID || o.getPaymentStatus() == PaymentStatus.FAILED)
                    && o.getPaymentMethod() != PaymentMethod.COD ? "unpaid" : "processing";
        };
    }
}
