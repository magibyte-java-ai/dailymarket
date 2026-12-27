package com.dailymarket.order.service;

import com.dailymarket.order.config.OrderProperties;
import com.dailymarket.order.document.DocumentService;
import com.dailymarket.order.domain.Actor;
import com.dailymarket.order.domain.EinvoiceRequest;
import com.dailymarket.order.domain.Order;
import com.dailymarket.order.domain.OrderAdjustment;
import com.dailymarket.order.domain.OrderItem;
import com.dailymarket.order.domain.OrderNote;
import com.dailymarket.order.domain.OrderStateMachine;
import com.dailymarket.order.domain.OrderStatus;
import com.dailymarket.order.domain.PaymentStatus;
import com.dailymarket.order.dto.AdminDtos;
import com.dailymarket.order.dto.AdminDtos.AdjustRequest;
import com.dailymarket.order.dto.AdminDtos.AdjustResponse;
import com.dailymarket.order.dto.AdminDtos.AdminOrderRow;
import com.dailymarket.order.dto.AdminDtos.BulkStatusRequest;
import com.dailymarket.order.dto.AdminDtos.EinvoiceActionRequest;
import com.dailymarket.order.dto.AdminDtos.OrderListFilter;
import com.dailymarket.order.dto.AdminDtos.PaymentStatusOnly;
import com.dailymarket.order.dto.AdminDtos.StatusResponse;
import com.dailymarket.order.dto.AdminDtos.UpdateStatusRequest;
import com.dailymarket.order.dto.OrderDtos.DocumentLink;
import com.dailymarket.order.dto.OrderDtos.EinvoiceView;
import com.dailymarket.order.dto.OrderDtos.NoteView;
import com.dailymarket.order.dto.OrderDtos.OrderView;
import com.dailymarket.order.mapper.OrderMapper;
import com.dailymarket.order.repository.EinvoiceRequestRepository;
import com.dailymarket.order.repository.OrderAdjustmentRepository;
import com.dailymarket.order.repository.OrderFulfillmentRepository;
import com.dailymarket.order.repository.OrderItemRepository;
import com.dailymarket.order.repository.OrderNoteRepository;
import com.dailymarket.order.repository.OrderRepository;
import com.dailymarket.order.service.AdjustmentCalculator.LineChange;
import com.dailymarket.order.service.AdjustmentCalculator.Result;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.OrderEvents.OrderAdjustedEvent;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.BulkResult;
import com.dailymarket.platform.web.PageQuery;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * admin.orders.* (frontend features/admin-ops, mocks admin-orders.ts): the orders table ("needs attention first"),
 * order detail, Move to…, packing adjustments, notes, e-Invoice and the packing slip. Permission key: orders.
 */
@Service
@RequiredArgsConstructor
public class AdminOrderService {

    public static final String PERMISSION = "orders";
    private static final Map<String, String> SORTABLE = Map.of(
            "createdAt", "o.created_at", "total", "s.amount_due", "status", "o.status",
            "orderNumber", "o.order_number", "customer", "lower(o.contact_name)", "statusChangedAt", "o.status_changed_at");
    private static final String HOURS = "(extract(epoch FROM (now() - o.status_changed_at)) / 3600.0)";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OrderRepository orders;
    private final OrderItemRepository items;
    private final OrderAdjustmentRepository adjustments;
    private final OrderNoteRepository notes;
    private final EinvoiceRequestRepository einvoices;
    private final OrderFulfillmentRepository fulfillments;
    private final OrderViewAssembler views;
    private final OrderLifecycle lifecycle;
    private final DocumentService documents;
    private final OrderMapper mapper;
    private final OutboxPublisher outbox;
    private final AdminAudit audit;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final OrderProperties props;
    private final Clock clock;

    public record RowsPage(List<AdminOrderRow> rows, int page, int pageSize, long total) {}

    /** 403 unless the staff member has the permission (or "*"). */
    public static void require(CurrentUser user, String permission) {
        if (!user.can(permission)) throw ApiException.forbidden("You don't have access to " + permission + ".");
    }

    // ------------------------------------------------------------------ list

    /** SQL: lagging (1/0) for the order's current stage, from dm.order.lagging-hours. */
    String laggingSql() {
        StringBuilder sb = new StringBuilder("(CASE");
        for (String s : List.of("ordered", "confirmed", "packed", "in_transit")) {
            Double h = props.laggingHoursFor(s);
            if (h != null) sb.append(" WHEN o.status = '").append(s).append("' AND ").append(HOURS).append(" > ").append(h.doubleValue()).append(" THEN 1");
        }
        return sb.append(" ELSE 0 END)").toString();
    }

    @Transactional(readOnly = true)
    public RowsPage list(OrderListFilter f, PageQuery page) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (f.q() != null && !f.q().isBlank()) {
            String text = f.q().trim();
            String like = "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            String digits = text.replaceAll("\\D", "");
            where.append(" AND (o.order_number::text ILIKE ? OR o.contact_name ILIKE ? OR o.contact_email::text ILIKE ?"
                    + " OR ('DMX00' || regexp_replace(o.order_number::text, '\\D', '', 'g')) ILIKE ?"
                    + " OR EXISTS (SELECT 1 FROM order_items i WHERE i.order_id = o.id AND i.product_name ILIKE ?)");
            for (int i = 0; i < 4; i++) args.add(like);
            args.add(like);
            if (digits.length() >= 4) {
                where.append(" OR regexp_replace(o.contact_phone, '\\D', '', 'g') LIKE ? OR regexp_replace(o.order_number::text, '\\D', '', 'g') LIKE ?");
                args.add("%" + digits + "%");
                args.add("%" + digits + "%");
            }
            where.append(")");
        }
        String stage = f.stage() != null && !f.stage().isBlank() ? f.stage() : f.status();
        if (stage != null && !stage.isBlank()) {
            if ("lagging".equals(stage)) {
                where.append(" AND ").append(laggingSql()).append(" = 1");
            } else {
                OrderStatus s;
                try {
                    s = OrderStatus.of(stage);
                } catch (IllegalArgumentException e) {
                    throw ApiException.validation("stage", "Choose ordered, confirmed, packed, in_transit, delivered, canceled or lagging");
                }
                where.append(" AND o.status = ?");
                args.add(s.dbValue());
            }
        }
        if (f.payment() != null && !f.payment().isBlank()) {
            switch (f.payment()) {
                case "paid" -> where.append(" AND o.payment_status IN ('paid','cod_collected')");
                case "unpaid" -> where.append(" AND o.payment_status IN ('unpaid','failed') AND o.payment_method <> 'cod'");
                case "cod" -> where.append(" AND o.payment_method = 'cod'");
                case "refunded" -> where.append(" AND o.payment_status IN ('refunded','partially_refunded')");
                default -> throw ApiException.validation("payment", "Choose paid, unpaid, cod or refunded");
            }
        }
        if (f.method() != null && !f.method().isBlank()) {
            if (!List.of("standard", "express", "scheduled", "special", "pickup").contains(f.method())) {
                throw ApiException.validation("method", "Choose standard, express, scheduled, special or pickup");
            }
            where.append(" AND s.delivery_method = ?");
            args.add(f.method());
        }
        if (f.from() != null && f.to() != null && f.to().isBefore(f.from())) {
            throw ApiException.validation("to", "The end date must be on or after the start date");
        }
        if (f.from() != null) {
            where.append(" AND o.created_at >= (?::date)::timestamp AT TIME ZONE 'Asia/Kuala_Lumpur'");
            args.add(f.from().toString());
        }
        if (f.to() != null) {
            where.append(" AND o.created_at < ((?::date) + 1)::timestamp AT TIME ZONE 'Asia/Kuala_Lumpur'");
            args.add(f.to().toString());
        }

        String from = " FROM order_summaries s JOIN orders o ON o.id = s.id LEFT JOIN order_fulfillments fu ON fu.order_id = s.id";
        long total = jdbc.queryForObject("SELECT count(*)" + from + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(page.pageSizeOrDefault());
        pageArgs.add(page.offset());
        List<AdminOrderRow> rows = jdbc.query("""
                SELECT s.order_number, s.created_at, s.status, s.customer_status, s.payment_status, o.payment_method,
                       s.item_count, s.amount_due, s.delivered_at, o.contact_name, o.contact_phone, o.contact_email,
                       s.delivery_method, s.delivery_date, s.slot_label, fu.zone_code,
                       %s AS hours_in_stage, %s AS lagging
                """.formatted(HOURS, laggingSql()) + from + where + orderBy(page.sort()) + " LIMIT ? OFFSET ?",
                this::row, pageArgs.toArray());
        return new RowsPage(rows, page.pageOrDefault(), page.pageSizeOrDefault(), total);
    }

    /** Default (and "lagging"): needs attention first = lagging orders, then the longest in their stage. */
    String orderBy(String sort) {
        if (sort == null || sort.isBlank() || "lagging".equals(sort)) {
            return " ORDER BY " + laggingSql() + " DESC, o.status_changed_at ASC, o.id DESC";
        }
        return switch (sort) {
            case "newest" -> " ORDER BY o.created_at DESC, o.id DESC";
            case "oldest" -> " ORDER BY o.created_at ASC, o.id ASC";
            case "total-desc" -> " ORDER BY s.amount_due DESC, o.created_at DESC";
            default -> {
                String[] bits = sort.split(",");
                String col = SORTABLE.get(bits[0].trim());
                if (col == null) throw ApiException.validation("sort", "Sort by one of: lagging, newest, oldest, total-desc, " + String.join(", ", SORTABLE.keySet()));
                boolean desc = bits.length > 1 && "desc".equalsIgnoreCase(bits[1].trim());
                yield " ORDER BY " + col + (desc ? " DESC" : " ASC") + ", o.created_at DESC";
            }
        };
    }

    private AdminOrderRow row(ResultSet rs, int n) throws SQLException {
        String number = rs.getString("order_number");
        double hours = rs.getDouble("hours_in_stage");
        String method = rs.getString("delivery_method");
        return new AdminOrderRow(number, rs.getObject("created_at", OffsetDateTime.class), rs.getString("status"),
                rs.getString("customer_status"),
                new PaymentStatusOnly(OrderViewAssembler.paymentStatus(PaymentStatus.of(rs.getString("payment_status")))),
                rs.getString("payment_method"), rs.getLong("item_count"), rs.getBigDecimal("amount_due"),
                rs.getObject("delivered_at", OffsetDateTime.class), rs.getString("contact_name"), rs.getString("contact_phone"),
                rs.getString("contact_email"), method, rs.getObject("delivery_date", java.time.LocalDate.class),
                rs.getString("zone_code"), rs.getString("slot_label"), OrderLabels.trackingNumber(number),
                Math.round(hours * 10) / 10.0, rs.getInt("lagging") == 1);
    }

    // ------------------------------------------------------------------ detail and changes

    @Transactional(readOnly = true)
    public OrderView get(String orderNumber) {
        return views.view(find(orderNumber), true);
    }

    @Transactional
    public StatusResponse updateStatus(String orderNumber, UpdateStatusRequest r, CurrentUser staff) {
        Order o = orders.lockByOrderNumber(orderNumber).orElseThrow(() -> ApiException.notFound("order", orderNumber));
        OrderStatus to = OrderStatus.of(r.status());
        OrderStatus from = o.getStatus();
        String note = r.note() == null || r.note().isBlank() ? null : r.note().trim();
        if (to == OrderStatus.CANCELED) {
            OrderStateMachine.requireMove(from, to);
            o.setCancelReason(note == null ? "Canceled by DailyMarket" : note);
            // nothing was collected: the order is closed as unpaid (paid orders are refunded by dm-payment-app-service)
            if (o.getPaymentStatus() == PaymentStatus.COD_DUE || o.getPaymentStatus() == PaymentStatus.UNPAID) {
                o.setPaymentStatus(PaymentStatus.FAILED);
            }
        }
        lifecycle.move(o, to, Actor.staff(staff), note);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("from", from.dbValue());
        details.put("to", to.dbValue());
        if (note != null) details.put("note", note);
        if (r.driverId() != null) details.put("driverId", r.driverId());
        audit.record("order.status", "order", o.getOrderNumber(),
                "Order " + o.getOrderNumber() + " → " + StatusLabels.adminLabel(to, false), details);
        boolean pickup = fulfillments.findById(o.getId()).map(f -> f.isPickup()).orElse(false);
        return new StatusResponse(o.getOrderNumber(), to.dbValue(), StatusLabels.adminLabel(to, pickup),
                views.tracking(o, pickup), views.history(o.getId(), true));
    }

    /** Each order in its own transaction: valid rows are applied, the others reported by index. */
    public BulkResult bulkStatus(BulkStatusRequest r, CurrentUser staff) {
        List<BulkResult.RowError> errors = new ArrayList<>();
        for (int i = 0; i < r.ids().size(); i++) {
            String id = r.ids().get(i);
            try {
                tx.executeWithoutResult(s -> updateStatus(id, new UpdateStatusRequest(r.status(), r.note(), null), staff));
            } catch (ApiException e) {
                errors.add(new BulkResult.RowError(i, id, e.reason(), e.getMessage()));
            }
        }
        return BulkResult.of(r.ids().size(), errors);
    }

    /**
     * Pick / weigh / pack. Lower weights and unavailable items are refunded by dm-payment-app-service (ORDER_ADJUSTED); for any
     * online payment extra weight is taken from the hold. The refund is made asynchronously, so {@code refund} is null
     * here and shows up in the order's refunds once dm-payment-app-service has made it.
     */
    @Transactional
    public AdjustResponse adjust(String orderNumber, AdjustRequest r, CurrentUser staff) {
        Order o = orders.lockByOrderNumber(orderNumber).orElseThrow(() -> ApiException.notFound("order", orderNumber));
        if (!OrderStateMachine.canAdjust(o.getStatus())) {
            throw ApiException.conflict("LOCKED", o.getStatus() == OrderStatus.IN_TRANSIT
                    ? "This order is already out for delivery." : "This order can't be adjusted any more (" + o.getStatus().dbValue() + ").");
        }
        List<OrderItem> lines = items.findByOrderIdOrderByLineNumber(o.getId());
        Map<Integer, OrderItem> byIndex = new LinkedHashMap<>();
        lines.forEach(i -> byIndex.put(i.getLineNumber().intValue(), i));
        Result res = AdjustmentCalculator.compute(
                lines.stream().map(i -> new AdjustmentCalculator.Line(i.getLineNumber(), i.getId(), i.getLineTotal(),
                        i.getFinalLineTotal(), i.isWeighed(), i.getEstimatedGrams(), i.getProductName())).toList(),
                r.items(), o.getTotalAmount(), o.amountDue(), o.getWeightHoldAmount(), o.getPaymentMethod());

        BigDecimal holdLeft = res.chargedFromHold();
        String staffNote = r.note() == null || r.note().isBlank() ? null : r.note().trim();
        for (LineChange c : res.changes()) {
            OrderItem i = byIndex.get(c.index());
            i.setOutcome(c.outcome());
            i.setActualGrams(c.actualGrams());
            i.setSubstituteName(c.substituteName());
            i.setFinalLineTotal(c.finalLineTotal());
            if (c.delta().signum() != 0) {
                OrderAdjustment a = new OrderAdjustment();
                a.setOrderId(o.getId());
                a.setOrderItemId(i.getId());
                a.setAmount(c.delta());
                BigDecimal charged = c.delta().signum() > 0 ? Money.min(c.delta(), holdLeft) : Money.ZERO;
                holdLeft = holdLeft.subtract(charged);
                a.setChargedFromHold(charged);
                a.setSettlement(Result.dbSettlement(o.getPaymentMethod(), c.delta()));
                a.setNote(staffNote == null ? c.note() : c.note() + ". " + staffNote);
                a.setStaffMemberId(staff.userId());
                a.setStaffName(staff.displayName());
                adjustments.save(a);
            }
        }
        items.saveAllAndFlush(lines);
        o.setFinalAmount(res.finalTotal());
        o.setHoldReleased(true);
        outbox.publish(OrderLifecycle.AGGREGATE, o.getId(), EventTypes.ORDER_ADJUSTED, new OrderAdjustedEvent(
                o.getId(), o.getOrderNumber(), o.getCustomerId(), o.getPaymentMethod().dbValue(), res.previousDue(),
                res.finalTotal(), res.difference(), res.settlement(), OffsetDateTime.now(clock).toInstant()));
        String diff = res.difference().signum() == 0 ? "no change"
                : (res.difference().signum() < 0 ? "refund RM" : "charge RM") + res.difference().abs().setScale(2);
        audit.record("order.adjust", "order", o.getOrderNumber(), "Order " + o.getOrderNumber() + " weighed / adjusted",
                Map.of("previous", res.previousDue(), "final", res.finalTotal(), "difference", res.difference(),
                        "settlement", res.settlement(), "lines", res.changes().size(), "detail", diff));
        return new AdjustResponse(o.getOrderNumber(), res.difference(), res.finalTotal(), res.settlement(), null,
                res.chargedFromHold(), views.items(o.getId()));
    }

    @Transactional
    public NoteView note(String orderNumber, String text, CurrentUser staff) {
        Order o = find(orderNumber);
        OrderNote n = new OrderNote();
        n.setOrderId(o.getId());
        n.setBody(text.trim());
        n.setStaffMemberId(staff.requireUserId());
        n.setStaffName(staff.displayName());
        notes.saveAndFlush(n);
        audit.record("order.note", "order", o.getOrderNumber(), "Note on " + o.getOrderNumber(), Map.of("text", n.getBody()));
        return mapper.toNote(n);
    }

    /** "Mark e-Invoice issued" (manual path; the MyInvois job issues them automatically when enabled) or reject. */
    @Transactional
    public EinvoiceView einvoice(String orderNumber, EinvoiceActionRequest r, CurrentUser staff) {
        Order o = find(orderNumber);
        EinvoiceRequest e = einvoices.findByOrderId(o.getId())
                .orElseThrow(() -> ApiException.businessRule("NO_EINVOICE", "This order has no e-Invoice request."));
        if ("issued".equals(e.getStatus())) {
            throw ApiException.conflict("ALREADY_ISSUED", ("e-Invoice " + (e.getUin() == null ? "" : e.getUin()) + " was already issued.").replace("  ", " "));
        }
        if ("reject".equals(r.action()) && (r.reason() == null || r.reason().isBlank())) {
            throw ApiException.validation("reason", "Tell the customer why");
        }
        e.setAttempts((short) (e.getAttempts() + 1));
        if ("issue".equals(r.action())) {
            String uin = e.getUin() != null ? e.getUin() : "LHDN-" + (1_000_000_000L + (long) (RANDOM.nextDouble() * 8_999_999_999L));
            e.setStatus("issued");
            e.setUin(uin);
            e.setIssuedAt(OffsetDateTime.now(clock));
            e.setLastError(null);
            audit.record("order.einvoice", "order", o.getOrderNumber(), "e-Invoice issued for " + o.getOrderNumber(), Map.of("uin", uin));
        } else {
            e.setStatus("rejected");
            e.setLastError(r.reason().trim());
            audit.record("order.einvoice", "order", o.getOrderNumber(), "e-Invoice rejected for " + o.getOrderNumber(), Map.of("reason", r.reason().trim()));
        }
        einvoices.saveAndFlush(e);
        return views.einvoice(e, true);
    }

    @Transactional
    public DocumentLink packingSlip(String orderNumber) {
        Order o = find(orderNumber);
        return documents.packingSlip(o, views.view(o, true));
    }

    private Order find(String orderNumber) {
        String n = orderNumber == null ? "" : orderNumber.trim().toUpperCase(Locale.ROOT);
        return orders.findByOrderNumber(n).orElseThrow(() -> ApiException.notFound("order", orderNumber));
    }

    static String statusMessage() {
        return AdminDtos.STATUS_MESSAGE;
    }
}
