package com.dailymarket.order.service;

import com.dailymarket.order.domain.ItemOutcome;
import com.dailymarket.order.domain.PaymentMethod;
import com.dailymarket.order.dto.AdminDtos.AdjustItem;
import com.dailymarket.platform.error.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Packing adjustments (admin.orders.adjust), as pure arithmetic:
 * <ul>
 *   <li>weighed line: {@code final = lineTotal × actualGrams / estimatedGrams} (480 g of a 500 g RM45.00 line = RM43.20);</li>
 *   <li>unavailable: 0; substituted / as ordered: the line total (same price);</li>
 *   <li>{@code finalTotal = total + Σ(current line amount − line total)}, never below 0;</li>
 *   <li>{@code difference = finalTotal − previous amount due}; settlement: COD → cod_amount, otherwise refund
 *       (negative), charge (positive) or none.</li>
 * </ul>
 */
public final class AdjustmentCalculator {

    private AdjustmentCalculator() {}

    /** The current state of an order line. {@code currentFinal} is null until it was packed. */
    public record Line(int index, Long orderItemId, BigDecimal lineTotal, BigDecimal currentFinal, boolean weighed,
                       Integer estimatedGrams, String name) {
        BigDecimal current() {
            return currentFinal != null ? currentFinal : lineTotal;
        }
    }

    /** What happens to one line. {@code delta} = new final − previous current amount (0 when nothing changed). */
    public record LineChange(int index, Long orderItemId, ItemOutcome outcome, Integer actualGrams, String substituteName,
                             BigDecimal finalLineTotal, BigDecimal delta, String note) {}

    /** {@code settlement}: event value (refund, charge, cod_amount, none). {@code dbSettlement}: order_adjustments value. */
    public record Result(List<LineChange> changes, BigDecimal previousDue, BigDecimal finalTotal, BigDecimal difference,
                         String settlement, BigDecimal chargedFromHold) {

        /** order_adjustments.settlement for one line delta (refund, hold_capture, cod_amount, none). */
        public static String dbSettlement(PaymentMethod method, BigDecimal delta) {
            if (delta.signum() == 0) return "none";
            if (method == PaymentMethod.COD) return "cod_amount";
            return delta.signum() < 0 ? "refund" : "hold_capture";
        }
    }

    public static Result compute(List<Line> lines, List<AdjustItem> requested, BigDecimal total, BigDecimal previousDue,
                                 BigDecimal weightHold, PaymentMethod method) {
        Map<Integer, Line> byIndex = new HashMap<>();
        lines.forEach(l -> byIndex.put(l.index(), l));
        Map<Integer, BigDecimal> newCurrent = new HashMap<>();
        List<LineChange> changes = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();

        for (int i = 0; i < requested.size(); i++) {
            AdjustItem r = requested.get(i);
            Line line = byIndex.get(r.index());
            if (line == null) throw ApiException.validation("items[" + i + "].index", "This order has no item " + r.index());
            if (!seen.add(r.index())) throw ApiException.validation("items[" + i + "].index", "Item " + r.index() + " is listed twice");
            ItemOutcome outcome = ItemOutcome.ofApi(r.outcome());
            // prototype: a substitution without a name is recorded as "Similar item"
            String substitute = outcome != ItemOutcome.SUBSTITUTED ? null
                    : r.substituteName() == null || r.substituteName().isBlank() ? "Similar item" : r.substituteName().trim();
            if (outcome == ItemOutcome.PENDING) throw ApiException.validation("items[" + i + "].outcome", "Choose as-ordered, substituted or unavailable");
            BigDecimal fin;
            String note;
            if (outcome == ItemOutcome.UNAVAILABLE) {
                fin = Money.ZERO;
                note = line.name() + " unavailable: not charged";
            } else if (line.weighed() && r.actualGrams() != null) {
                if (line.estimatedGrams() == null || line.estimatedGrams() <= 0) {
                    throw ApiException.validation("items[" + i + "].actualGrams", "This item has no estimated weight");
                }
                fin = line.lineTotal().multiply(BigDecimal.valueOf(r.actualGrams()))
                        .divide(BigDecimal.valueOf(line.estimatedGrams()), 2, RoundingMode.HALF_UP);
                note = (outcome == ItemOutcome.SUBSTITUTED ? "Substituted with " + substitute + ", weighed " : "Weighed ")
                        + r.actualGrams() + " g";
            } else {
                fin = Money.of(line.lineTotal());
                note = outcome == ItemOutcome.SUBSTITUTED ? "Substituted with " + substitute : line.name() + " packed as ordered";
            }
            BigDecimal delta = Money.of(fin.subtract(line.current()));
            newCurrent.put(line.index(), fin);
            changes.add(new LineChange(line.index(), line.orderItemId(), outcome, r.actualGrams(),
                    outcome == ItemOutcome.SUBSTITUTED ? substitute : null, Money.of(fin), delta, note));
        }

        BigDecimal sumDelta = BigDecimal.ZERO;
        for (Line l : lines) {
            BigDecimal cur = newCurrent.getOrDefault(l.index(), l.current());
            sumDelta = sumDelta.add(cur.subtract(l.lineTotal()));
        }
        BigDecimal finalTotal = Money.max0(total.add(sumDelta));
        BigDecimal difference = Money.of(finalTotal.subtract(previousDue));
        String settlement;
        if (difference.signum() == 0) settlement = "none";
        else if (method == PaymentMethod.COD) settlement = "cod_amount";
        else settlement = difference.signum() < 0 ? "refund" : "charge";
        // paid online (FPX, card, e-wallet): extra weight is taken from the weight hold, up to the hold
        BigDecimal charged = method != PaymentMethod.COD && difference.signum() > 0
                ? Money.min(difference, Money.nz(weightHold)) : Money.ZERO;
        return new Result(changes, Money.of(previousDue), finalTotal, difference, settlement, Money.of(charged));
    }
}
