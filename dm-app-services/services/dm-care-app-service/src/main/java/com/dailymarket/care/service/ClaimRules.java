package com.dailymarket.care.service;

import com.dailymarket.care.client.OrderClient;
import com.dailymarket.care.domain.ClaimItem;
import com.dailymarket.care.dto.CareDtos.ClaimItemRequest;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Pure claim rules: ownership, delivered, the 3-day window (also a DB CHECK), item lines and amounts, decisions. */
public final class ClaimRules {

    public static final Duration WINDOW = Duration.ofDays(3);
    /** The storefront's labels (frontend schemas.ts CLAIM_REASONS); also the claim_items CHECK (V3). */
    public static final List<String> REASONS = List.of("Not fresh / spoiled", "Damaged or leaking", "Missing item", "Wrong item or cut",
            "Weight much lower than ordered", "Other");
    public static final int MAX_PHOTOS = 5;
    public static final int MAX_NOTE = 1000;

    private ClaimRules() {}

    /** Someone else's order is "not found"; not yet delivered → 409 NOT_DELIVERED; after 3 days → 409 WINDOW_CLOSED. */
    public static void checkEligible(OrderClient.OrderView order, long customerId, OffsetDateTime now) {
        if (!Objects.equals(order.customerId(), customerId)) throw ApiException.notFound("Order", order.orderNumber());
        if (!"delivered".equals(order.status())) {
            throw ApiException.conflict("NOT_DELIVERED", "You can report a problem once the order is delivered.");
        }
        if (order.deliveredAt() == null || now.isAfter(order.deliveredAt().plus(WINDOW))) {
            throw ApiException.conflict("WINDOW_CLOSED", "Problems can be reported within 3 days of delivery.");
        }
    }

    /**
     * Items must be lines of the order (by index), each once, 1 ≤ qty ≤ ordered − already reported in claims that weren't
     * rejected, with one of {@link #REASONS}. amount = line total × qty / ordered qty. All problems are reported together as
     * 400 VALIDATION_FAILED / ITEM_NOT_IN_ORDER with fields "items.&lt;k&gt;.index|qty|reason" (k = position in the request).
     */
    public static List<ClaimItem> items(OrderClient.OrderView order, List<ClaimItemRequest> requested, Map<Integer, Integer> alreadyReported) {
        List<OrderClient.Item> lines = order.items() == null ? List.of() : order.items();
        Set<Integer> seen = new HashSet<>();
        Map<String, String> fields = new LinkedHashMap<>();
        List<ClaimItem> out = new ArrayList<>();
        for (int k = 0; k < requested.size(); k++) {
            ClaimItemRequest r = requested.get(k);
            Integer index = r == null ? null : r.index();
            if (index == null || index < 0 || index >= lines.size() || !seen.add(index)) {
                fields.put("items." + k + ".index", "That item isn't part of this order");
                continue;
            }
            OrderClient.Item line = lines.get(index);
            int ordered = line.quantity() == null || line.quantity() < 1 ? 1 : line.quantity();
            int left = ordered - alreadyReported.getOrDefault(index, 0);
            Integer qty = r.qty();
            if (qty == null || qty < 1 || qty > left) {
                fields.put("items." + k + ".qty", left > 0 ? "Choose 1 to " + left : "You already reported this item");
                continue;
            }
            if (r.reason() == null || !REASONS.contains(r.reason())) {
                fields.put("items." + k + ".reason", "Choose a reason");
                continue;
            }
            ClaimItem i = new ClaimItem();
            i.setOrderItemId(line.orderItemId());
            i.setLineNumber(index.shortValue());
            i.setItemName(line.name() == null || line.name().isBlank() ? "Item " + (index + 1) : line.name());
            i.setQuantity(qty);
            i.setReason(r.reason());
            BigDecimal total = line.lineTotal() == null ? BigDecimal.ZERO : line.lineTotal();
            i.setAmount(total.multiply(BigDecimal.valueOf(qty)).divide(BigDecimal.valueOf(ordered), 2, RoundingMode.HALF_UP));
            out.add(i);
        }
        if (!fields.isEmpty()) throw new ApiException(ErrorCode.VALIDATION_FAILED, "ITEM_NOT_IN_ORDER", "Check the items you picked", fields);
        return out;
    }

    /** Up to 5 distinct non-blank photo URLs, in order. */
    public static List<String> photos(List<String> photos) {
        if (photos == null) return List.of();
        return photos.stream().filter(u -> u != null && !u.isBlank()).map(String::trim).distinct().limit(MAX_PHOTOS).toList();
    }

    /** Trimmed, at most 1000 characters; blank → null. */
    public static String note(String note) {
        if (note == null || note.isBlank()) return null;
        String n = note.trim();
        return n.length() > MAX_NOTE ? n.substring(0, MAX_NOTE) : n;
    }

    /** The decision to store and publish. */
    public record Decision(boolean approved, BigDecimal amount, String destination, String eventDecision, String settlement) {}

    /**
     * Rejected: no refund (any amount is ignored). Approved: amount blank or 0 = the claimed amount, never above it;
     * destination = {@code to}, else the customer's choice when it is "original", else the wallet.
     */
    public static Decision decide(String decision, BigDecimal amount, String to, BigDecimal claimed, String requested) {
        if (decision.startsWith("reject")) return new Decision(false, BigDecimal.ZERO.setScale(2), null, "reject", "none");
        String dest;
        if (to == null || to.isBlank()) {
            dest = "original".equals(requested) ? "original" : "wallet";
        } else if ("wallet".equals(to) || "original".equals(to)) {
            dest = to;
        } else if ("replacement".equals(to) || "replace".equals(to) || "none".equals(to)) {
            throw new ApiException(ErrorCode.BUSINESS_RULE, "SETTLEMENT_UNSUPPORTED",
                    "Approved claims are refunded to the wallet or the original payment method.");
        } else {
            throw ApiException.validation("to", "Refund to wallet or original");
        }
        BigDecimal value = (amount == null || amount.signum() == 0 ? claimed : amount).setScale(2, RoundingMode.HALF_UP);
        if (value.signum() <= 0) throw ApiException.validation("amount", "Enter the refund amount");
        if (value.compareTo(claimed) > 0) {
            throw ApiException.businessRule("OVER_CLAIM", "You can refund up to RM" + claimed.setScale(2, RoundingMode.HALF_UP) + ".");
        }
        boolean partial = decision.equals("partial") || value.compareTo(claimed) < 0;
        return new Decision(true, value, dest, partial ? "partial" : "approve", dest);
    }
}
