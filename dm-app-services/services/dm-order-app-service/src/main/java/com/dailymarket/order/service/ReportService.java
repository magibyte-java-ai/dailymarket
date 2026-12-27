package com.dailymarket.order.service;

import com.dailymarket.order.client.PaymentClient;
import com.dailymarket.order.config.OrderProperties;
import com.dailymarket.order.dto.AdminDtos.CouponUse;
import com.dailymarket.order.dto.AdminDtos.Dashboard;
import com.dailymarket.order.dto.AdminDtos.DayRow;
import com.dailymarket.order.dto.AdminDtos.SalesReport;
import com.dailymarket.order.dto.AdminDtos.StageCount;
import com.dailymarket.order.dto.AdminDtos.TopProduct;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * admin.dashboard, admin.reports.sales and admin.reports.export (mocks admin-orders.ts salesReport / exportCsv).
 * Business days are Asia/Kuala_Lumpur dates; the range is "the last N days" from now. Revenue = final (weighed) total
 * of orders that weren't canceled; the day bars use the checkout totals; top products use the ordered line totals.
 */
@Service
@RequiredArgsConstructor
public class ReportService {

    public static final String PERMISSION = "reports";
    private static final String KL_SQL = "'Asia/Kuala_Lumpur'";
    private static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");
    private static final List<String> STAGES = List.of("ordered", "confirmed", "packed", "in_transit", "delivered", "canceled");
    private static final Set<String> PAID = Set.of("paid", "partially_refunded", "refunded", "cod_collected");

    private final JdbcTemplate jdbc;
    private final OrderProperties props;
    private final PaymentClient payments;
    private final AdminAudit audit;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Dashboard dashboard() {
        Map<String, Object> today = jdbc.queryForMap("""
                SELECT count(*) AS n, coalesce(sum(total_amount) FILTER (WHERE status <> 'canceled'), 0) AS revenue FROM orders
                 WHERE (created_at AT TIME ZONE %s)::date = (now() AT TIME ZONE %s)::date
                """.formatted(KL_SQL, KL_SQL));
        Map<String, Object> week = jdbc.queryForMap("""
                SELECT count(*) AS n, coalesce(sum(total_amount), 0) AS revenue FROM orders
                 WHERE status <> 'canceled' AND created_at >= now() - interval '7 days'
                """);
        List<StageCount> stages = new ArrayList<>();
        for (String s : STAGES) {
            Double h = props.laggingHoursFor(s);
            Map<String, Object> r = jdbc.queryForMap("""
                    SELECT count(*) AS n, count(*) FILTER (WHERE ? AND status_changed_at < now() - make_interval(secs => ?)) AS lagging
                      FROM orders WHERE status = ?
                    """, h != null, h == null ? 0 : h * 3600, s);
            stages.add(new StageCount(s, ((Number) r.get("n")).longValue(), ((Number) r.get("lagging")).longValue()));
        }
        // lowStock / openClaims / activeCoupons belong to inventory, care and pricing (no internal contract yet): null
        return new Dashboard(((Number) today.get("n")).longValue(), Money.of((BigDecimal) today.get("revenue")),
                Money.of((BigDecimal) week.get("revenue")), ((Number) week.get("n")).longValue(), null, null, null, stages);
    }

    @Transactional(readOnly = true)
    public SalesReport sales(int d) {
        Map<String, Object> head = jdbc.queryForMap("""
                SELECT count(*) AS n, coalesce(sum(coalesce(final_amount, total_amount)), 0) AS revenue,
                       coalesce(sum(sst_amount), 0) AS sst
                  FROM orders WHERE status <> 'canceled' AND created_at >= now() - make_interval(days => ?)
                """, d);
        long n = ((Number) head.get("n")).longValue();
        BigDecimal revenue = Money.of((BigDecimal) head.get("revenue"));

        // refunds of every order placed in the range (canceled ones too), from dm-payment-app-service
        List<Long> ids = jdbc.queryForList("SELECT id FROM orders WHERE created_at >= now() - make_interval(days => ?)", Long.class, d);
        BigDecimal refunds = payments.refundTotals(ids).values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<LocalDate, DayRow> found = new HashMap<>();
        jdbc.query("""
                SELECT (created_at AT TIME ZONE %s)::date AS day, coalesce(sum(total_amount), 0) AS revenue, count(*) AS n
                  FROM orders WHERE status <> 'canceled' AND created_at >= now() - make_interval(days => ?)
                 GROUP BY 1
                """.formatted(KL_SQL), rs -> {
            LocalDate day = rs.getObject("day", LocalDate.class);
            found.put(day, new DayRow(day, Money.of(rs.getBigDecimal("revenue")), rs.getLong("n")));
        }, d);
        LocalDate today = LocalDate.now(clock.withZone(KL));
        List<DayRow> byDay = new ArrayList<>();
        for (int i = d - 1; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            byDay.add(found.getOrDefault(day, new DayRow(day, Money.ZERO, 0)));
        }
        List<TopProduct> top = jdbc.query("""
                SELECT i.product_slug::text AS slug, min(i.product_name) AS name, sum(i.quantity) AS qty, sum(i.line_total) AS sales
                  FROM order_items i JOIN orders o ON o.id = i.order_id
                 WHERE o.status <> 'canceled' AND o.created_at >= now() - make_interval(days => ?)
                 GROUP BY i.product_slug ORDER BY sales DESC, slug LIMIT 8
                """, (rs, i) -> new TopProduct(rs.getString("slug"), shortName(rs.getString("name")), rs.getLong("qty"),
                Money.of(rs.getBigDecimal("sales"))), d);
        List<CouponUse> coupons = jdbc.query("""
                SELECT upper(coupon_code::text) AS code, count(*) AS uses FROM orders
                 WHERE coupon_code IS NOT NULL AND status <> 'canceled' AND created_at >= now() - make_interval(days => ?)
                 GROUP BY 1 ORDER BY uses DESC, code
                """, (rs, i) -> new CouponUse(rs.getString("code"), rs.getLong("uses")), d);
        BigDecimal aov = n == 0 ? Money.ZERO : revenue.divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP);
        return new SalesReport(d, revenue, n, aov, Money.of(refunds), Money.of((BigDecimal) head.get("sst")), byDay, top, coupons);
    }

    /**
     * The prototype's two exports: {@code orders} (every order placed in the range) and {@code products} (sales per
     * product, canceled orders left out). Records the export in the audit log.
     */
    @Transactional
    public String export(String type, int d) {
        requireType(type);
        StringBuilder out = new StringBuilder();
        if ("orders".equals(type)) {
            out.append(csvRow(List.of("order_id", "date", "status", "customer", "items", "subtotal", "discount", "sst", "shipping",
                    "total", "refunded", "payment")));
            List<Object[]> rows = jdbc.query("""
                    SELECT o.id, o.order_number::text, o.created_at, o.status, o.contact_name, s.item_count, o.subtotal_amount,
                           o.coupon_discount, o.sst_amount, o.shipping_fee - o.shipping_discount, o.total_amount, o.payment_method, o.payment_status
                      FROM orders o JOIN order_summaries s ON s.id = o.id
                     WHERE o.created_at >= now() - make_interval(days => ?) ORDER BY o.created_at DESC
                    """, (rs, i) -> new Object[] {rs.getLong(1), rs.getString(2), rs.getObject(3, OffsetDateTime.class), rs.getString(4),
                    rs.getString(5), rs.getLong(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getBigDecimal(9), rs.getBigDecimal(10),
                    rs.getBigDecimal(11), rs.getString(12), rs.getString(13)}, d);
            Map<Long, BigDecimal> refunded = payments.refundTotals(rows.stream().map(r -> (Long) r[0]).toList());
            for (Object[] r : rows) {
                String pay = "cod".equals(r[11]) ? "cod" : PAID.contains((String) r[12]) ? "paid" : "unpaid";
                out.append(csvRow(List.of(r[1], ((OffsetDateTime) r[2]).withOffsetSameInstant(ZoneOffset.UTC).toString(), r[3], r[4], r[5],
                        num((BigDecimal) r[6]), num((BigDecimal) r[7]), num((BigDecimal) r[8]), num((BigDecimal) r[9]), num((BigDecimal) r[10]),
                        num(refunded.getOrDefault((Long) r[0], BigDecimal.ZERO)), pay)));
            }
        } else {
            out.append(csvRow(List.of("product_id", "name", "qty", "sales")));
            jdbc.query("""
                    SELECT i.product_slug::text AS slug, min(i.product_name) AS name, sum(i.quantity) AS qty, sum(i.line_total) AS sales
                      FROM order_items i JOIN orders o ON o.id = i.order_id
                     WHERE o.status <> 'canceled' AND o.created_at >= now() - make_interval(days => ?)
                     GROUP BY i.product_slug ORDER BY sales DESC, slug
                    """, rs -> {
                out.append(csvRow(List.of(rs.getString("slug"), rs.getString("name"), rs.getLong("qty"), num(rs.getBigDecimal("sales")))));
            }, d);
        }
        audit.record("report.export", "report", type, "Exported " + type + " CSV (last " + d + " days)", Map.of("days", d));
        return out.toString();
    }

    public static void requireType(String type) {
        if (!"orders".equals(type) && !"products".equals(type)) throw ApiException.notFound("report", type);
    }

    /** 1 to 366 (400 days: "Choose 1 to 366 days"). */
    public static int days(String raw) {
        try {
            int d = Integer.parseInt(raw == null ? "30" : raw.trim());
            if (d >= 1 && d <= 366) return d;
        } catch (NumberFormatException ignored) {
            // falls through
        }
        throw ApiException.validation("days", "Choose 1 to 366 days");
    }

    private static String shortName(String name) {
        if (name == null) return null;
        int bar = name.indexOf('|');
        return bar < 0 ? name.trim() : name.substring(0, bar).trim();
    }

    /** A number as the prototype's CSV writes it (12.5, 0, 33.9). */
    static String num(BigDecimal v) {
        if (v == null || v.signum() == 0) return "0";
        return v.stripTrailingZeros().toPlainString();
    }

    static String csvRow(List<?> cells) {
        List<String> out = new ArrayList<>();
        for (Object c : cells) out.add(csv(c == null ? null : String.valueOf(c)));
        return String.join(",", out) + "\n";
    }

    /** RFC 4180 quoting; also neutralises spreadsheet formulas (=, +, -, @). */
    static String csv(String v) {
        if (v == null) return "";
        String s = v;
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0 && !s.matches("^-?[0-9.]+$")) s = "'" + s;
        return s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("'") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }
}
