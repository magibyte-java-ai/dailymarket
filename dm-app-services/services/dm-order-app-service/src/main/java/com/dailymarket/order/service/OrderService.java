package com.dailymarket.order.service;

import com.dailymarket.order.client.CartClient;
import com.dailymarket.order.client.CatalogClient;
import com.dailymarket.order.client.CatalogClient.ProductSnapshot;
import com.dailymarket.order.client.CatalogClient.Variant;
import com.dailymarket.order.config.OrderProperties;
import com.dailymarket.order.document.DocumentService;
import com.dailymarket.order.domain.Actor;
import com.dailymarket.order.domain.Order;
import com.dailymarket.order.domain.OrderItem;
import com.dailymarket.order.domain.OrderItemOption;
import com.dailymarket.order.domain.OrderStateMachine;
import com.dailymarket.order.domain.OrderStatus;
import com.dailymarket.order.domain.OrderSummaryView;
import com.dailymarket.order.domain.PaymentMethod;
import com.dailymarket.order.domain.PaymentStatus;
import com.dailymarket.order.dto.InternalOrderDto;
import com.dailymarket.order.dto.OrderDtos.CancelResponse;
import com.dailymarket.order.dto.OrderDtos.CustomerOrderStats;
import org.springframework.data.domain.PageRequest;
import com.dailymarket.order.dto.OrderDtos.DocumentLink;
import com.dailymarket.order.dto.OrderDtos.FirstItem;
import com.dailymarket.order.dto.OrderDtos.OrderSummaryDto;
import com.dailymarket.order.dto.OrderDtos.OrderView;
import com.dailymarket.order.dto.OrderDtos.PaymentMethodChange;
import com.dailymarket.order.dto.OrderDtos.RefundInfo;
import com.dailymarket.order.dto.OrderDtos.ReorderResponse;
import com.dailymarket.order.dto.OrderDtos.Skipped;
import com.dailymarket.order.dto.OrderDtos.SummaryFulfilment;
import com.dailymarket.order.repository.OrderItemOptionRepository;
import com.dailymarket.order.repository.OrderItemRepository;
import com.dailymarket.order.repository.OrderRepository;
import com.dailymarket.order.repository.OrderSummaryRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.PageQuery;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;

/** Customer endpoints (orders.mine/get/cancel/reorder/receipt, mocks orders.ts) and the internal order endpoints. */
@Service
@RequiredArgsConstructor
public class OrderService {

    private static final List<String> CUSTOMER_STATUSES = List.of("unpaid", "processing", "shipping", "delivered", "canceled");

    private final OrderRepository orders;
    private final OrderSummaryRepository summaries;
    private final OrderItemRepository items;
    private final OrderItemOptionRepository options;
    private final OrderViewAssembler views;
    private final OrderLifecycle lifecycle;
    private final DocumentService documents;
    private final CatalogClient catalog;
    private final CartClient cart;
    private final OrderProperties props;
    private final Clock clock;

    /** A page of My Orders plus the tab counters ({@code meta.counts}). */
    public record MinePage(Page<OrderSummaryDto> page, Map<String, Long> counts) {}

    @Transactional(readOnly = true)
    public MinePage mine(CurrentUser user, String status, PageQuery page) {
        Long customerId = user.requireCustomerId();
        Pageable pageable = page.toPageable(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        Page<OrderSummaryView> rows;
        if (status == null || status.isBlank() || "all".equals(status)) {
            rows = summaries.findByCustomerId(customerId, pageable);
        } else if (!CUSTOMER_STATUSES.contains(status)) {
            throw ApiException.validation("status", "Choose one of: all, " + String.join(", ", CUSTOMER_STATUSES));
        } else {
            rows = summaries.findByCustomerIdAndCustomerStatus(customerId, status, pageable);
        }
        Map<Long, OrderItem> first = rows.isEmpty() ? Map.of() : items.findByOrderIdInAndLineNumber(
                        rows.getContent().stream().map(OrderSummaryView::getId).toList(), (short) 0)
                .stream().collect(Collectors.toMap(OrderItem::getOrderId, Function.identity(), (a, b) -> a));
        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put("all", 0L);
        CUSTOMER_STATUSES.forEach(s -> counts.put(s, 0L));
        for (Object[] r : summaries.countByCustomerStatus(customerId)) {
            long n = ((Number) r[1]).longValue();
            counts.merge(String.valueOf(r[0]), n, Long::sum);
            counts.merge("all", n, Long::sum);
        }
        return new MinePage(rows.map(s -> summary(s, first.get(s.getId()))), counts);
    }

    static OrderSummaryDto summary(OrderSummaryView s, OrderItem first) {
        String method = s.getDeliveryMethod();
        return new OrderSummaryDto(s.getOrderNumber(), s.getStatus().dbValue(), s.getCustomerStatus(), s.getCreatedAt(),
                s.getAmountDue(), s.getItemCount() == null ? 0 : s.getItemCount(),
                first == null ? null : new FirstItem(first.getProductName(), first.getImageUrl()),
                OrderViewAssembler.paymentStatus(s.getPaymentStatus()),
                method == null ? null : new SummaryFulfilment("pickup".equals(method) ? "pickup" : "delivery", method,
                        s.getDeliveryDate(), s.getSlotLabel()),
                s.getDeliveredAt(), Boolean.TRUE.equals(s.getCanCancel()));
    }

    @Transactional(readOnly = true)
    public OrderView get(CurrentUser user, String orderNumber) {
        return views.view(owned(user, orderNumber), false);
    }

    /** orders.cancel: ordered / confirmed only; a paid order is refunded by dm-payment-app-service (ORDER_CANCELED). */
    @Transactional
    public CancelResponse cancel(CurrentUser user, String orderNumber, String reason, String note) {
        Order o = owned(user, orderNumber);
        o = orders.lockById(o.getId()).orElseThrow();
        if (!OrderStateMachine.customerCanCancel(o.getStatus())) {
            throw ApiException.conflict("CANNOT_CANCEL", o.getStatus() == OrderStatus.CANCELED
                    ? "This order is already canceled."
                    : "This order is already packed, so it can't be canceled online. Please contact us.");
        }
        String why = note == null || note.isBlank() ? reason.trim() : reason.trim() + ": " + note.trim();
        lifecycle.cancelIfPossible(o, why, Actor.customer(user));
        boolean paid = o.getPaymentStatus() == PaymentStatus.PAID || o.getPaymentStatus() == PaymentStatus.PARTIALLY_REFUNDED;
        BigDecimal amount = o.amountDue().setScale(2, RoundingMode.HALF_UP);
        if (o.getPaymentStatus() == PaymentStatus.COD_DUE) o.setPaymentStatus(PaymentStatus.UNPAID);
        RefundInfo refund = paid ? new RefundInfo("pending", amount, "Original payment method", OffsetDateTime.now(clock)) : null;
        String message = paid
                ? "Order " + o.getOrderNumber() + " canceled. Your refund of RM" + amount + " is on its way (3–7 working days)."
                : "Order " + o.getOrderNumber() + " canceled.";
        return new CancelResponse(views.view(o, false), refund, message);
    }

    /**
     * orders.reorder ("Order again" on the whole order): each line goes back into the cart with the same size (else the
     * first one), cut, add-ons and quantity; unavailable or sold-out lines are skipped. None added → 409 OUT_OF_STOCK.
     */
    @Transactional(readOnly = true)
    public ReorderResponse reorder(CurrentUser user, String orderNumber) {
        Order o = owned(user, orderNumber);
        List<OrderItem> lines = items.findByOrderIdOrderByLineNumber(o.getId());
        Map<Long, ProductSnapshot> products = catalog.byIds(lines.stream().map(OrderItem::getProductId).distinct().toList())
                .stream().collect(Collectors.toMap(ProductSnapshot::productId, Function.identity(), (a, b) -> a));
        Map<Long, List<OrderItemOption>> opts = options.findByOrderItemIdInOrderById(lines.stream().map(OrderItem::getId).toList())
                .stream().collect(Collectors.groupingBy(OrderItemOption::getOrderItemId));
        int added = 0;
        List<Skipped> skipped = new ArrayList<>();
        String cartId = null;
        for (OrderItem i : lines) {
            ProductSnapshot p = products.get(i.getProductId());
            if (p == null || !p.active() || p.variants().isEmpty()) {
                skipped.add(new Skipped(i.getProductSlug(), i.getProductName(), "UNAVAILABLE"));
                continue;
            }
            Variant v = p.variants().stream().filter(x -> Objects.equals(x.variantId(), i.getVariantId())).findFirst()
                    .or(() -> p.variants().stream().filter(x -> i.getVariantLabel().equalsIgnoreCase(x.label())).findFirst())
                    .orElse(p.variants().getFirst());
            List<OrderItemOption> chosen = opts.getOrDefault(i.getId(), List.of());
            String cut = chosen.stream().filter(x -> "cutting".equalsIgnoreCase(x.getGroupCode())).map(OrderItemOption::getName).findFirst().orElse(null);
            List<String> addons = chosen.stream().filter(x -> !"cutting".equalsIgnoreCase(x.getGroupCode())).map(OrderItemOption::getName).toList();
            try {
                Map<String, Object> c = cart.addItem(new CartClient.AddItem(p.slug(), v.code() != null ? v.code() : String.valueOf(v.variantId()),
                        i.getQuantity(), cut, addons));
                if (c != null && c.get("id") != null) cartId = String.valueOf(c.get("id"));
                added++;
            } catch (HttpClientErrorException e) {
                String reason = reasonOf(e);
                skipped.add(new Skipped(i.getProductSlug(), i.getProductName(), reason.contains("STOCK") ? "OUT_OF_STOCK" : "UNAVAILABLE"));
            }
        }
        if (added == 0) throw ApiException.conflict("OUT_OF_STOCK", "Sorry, none of these items are in stock right now.");
        return new ReorderResponse(added, skipped, cartId == null ? "c-" + user.requireCustomerId() : cartId);
    }

    /** orders.receipt: a fresh PDF of the order as it stands (weights, refunds, e-Invoice) behind a short-lived link. */
    @Transactional
    public DocumentLink receipt(CurrentUser user, String orderNumber) {
        Order o = owned(user, orderNumber);
        return documents.receipt(o, views.view(o, false));
    }

    // ------------------------------------------------------------------ internal

    @Transactional(readOnly = true)
    public InternalOrderDto internalByNumber(String orderNumber) {
        return views.internal(find(orderNumber));
    }

    @Transactional(readOnly = true)
    public InternalOrderDto internalById(Long id) {
        return views.internal(orders.findById(id).orElseThrow(() -> ApiException.notFound("order", id)));
    }

    /** The customer's Order view (dm-payment-app-service returns it with payments.update). */
    @Transactional(readOnly = true)
    public OrderView internalView(String orderNumber) {
        return views.view(find(orderNumber), false);
    }

    /**
     * "Choose another method" on an unpaid order (dm-payment-app-service, before it starts the new attempt). Cash on delivery
     * makes the order COD-due (delivery only, up to the COD limit); an online method makes it unpaid again.
     */
    @Transactional
    public void changePaymentMethod(String orderNumber, PaymentMethodChange r) {
        Order o = orders.lockByOrderNumber(orderNumber).orElseThrow(() -> ApiException.notFound("order", orderNumber));
        if (o.getStatus() == OrderStatus.CANCELED) throw ApiException.conflict("ORDER_CANCELED", "Order " + o.getOrderNumber() + " was canceled.");
        if (Set.of(PaymentStatus.PAID, PaymentStatus.COD_COLLECTED, PaymentStatus.PARTIALLY_REFUNDED, PaymentStatus.REFUNDED).contains(o.getPaymentStatus())) {
            throw ApiException.conflict("ALREADY_PAID", "Order " + o.getOrderNumber() + " is already paid.");
        }
        PaymentMethod m = switch (r.type()) {
            case "fpx" -> PaymentMethod.FPX;
            case "card" -> PaymentMethod.CARD;
            case "ewallet" -> PaymentMethod.EWALLET;
            case "cod" -> PaymentMethod.COD;
            default -> throw ApiException.validation("type", "Choose a payment method.");
        };
        o.setPaymentMethod(m);
        o.setPaymentProvider(r.provider() == null || r.provider().isBlank() ? null : r.provider().trim());
        if (m == PaymentMethod.COD) o.setPaymentStatus(PaymentStatus.COD_DUE);
        else if (o.getPaymentStatus() == PaymentStatus.COD_DUE) o.setPaymentStatus(PaymentStatus.UNPAID);
    }

    /** Order counts and spend per customer; customers without orders come back with zeros. */
    @Transactional(readOnly = true)
    public List<CustomerOrderStats> customerStats(List<Long> customerIds) {
        List<Long> ids = customerIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) return List.of();
        Map<Long, CustomerOrderStats> found = new java.util.HashMap<>();
        for (Object[] r : orders.statsByCustomer(ids)) {
            Long id = ((Number) r[0]).longValue();
            BigDecimal spent = r[2] == null ? BigDecimal.ZERO : new BigDecimal(r[2].toString());
            found.put(id, new CustomerOrderStats(id, ((Number) r[1]).longValue(), spent.setScale(2, RoundingMode.HALF_UP), (OffsetDateTime) r[3]));
        }
        return ids.stream().map(id -> found.getOrDefault(id, new CustomerOrderStats(id, 0, BigDecimal.ZERO.setScale(2), null))).toList();
    }

    /** A customer's orders, newest first, as OrderSummary (dm-customer-app-service admin detail and data export). */
    @Transactional(readOnly = true)
    public List<OrderSummaryDto> customerOrders(Long customerId, int limit) {
        int n = Math.max(1, Math.min(limit, 500));
        Page<OrderSummaryView> rows = summaries.findByCustomerId(customerId,
                PageRequest.of(0, n, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        Map<Long, OrderItem> first = rows.isEmpty() ? Map.of() : items.findByOrderIdInAndLineNumber(
                        rows.getContent().stream().map(OrderSummaryView::getId).toList(), (short) 0)
                .stream().collect(Collectors.toMap(OrderItem::getOrderId, Function.identity(), (a, b) -> a));
        return rows.getContent().stream().map(s -> summary(s, first.get(s.getId()))).toList();
    }

    // ------------------------------------------------------------------ helpers

    private Order find(String orderNumber) {
        return orders.findByOrderNumber(orderNumber).orElseThrow(() -> ApiException.notFound("order", orderNumber));
    }

    /** The caller's own order; anyone else's is reported as not found (never 403). */
    private Order owned(CurrentUser user, String orderNumber) {
        Long customerId = user.requireCustomerId();
        return orders.findByOrderNumber(orderNumber)
                .filter(o -> customerId.equals(o.getCustomerId()))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "NOT_FOUND", "Order " + orderNumber + " was not found"));
    }

    private static String reasonOf(HttpClientErrorException e) {
        String body = e.getResponseBodyAsString();
        int i = body.indexOf("\"reason\":\"");
        if (i >= 0) {
            int start = i + 10;
            int end = body.indexOf('"', start);
            if (end > start) return body.substring(start, end);
        }
        return "UNAVAILABLE";
    }
}
