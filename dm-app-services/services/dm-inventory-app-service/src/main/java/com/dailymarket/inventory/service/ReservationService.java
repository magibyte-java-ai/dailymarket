package com.dailymarket.inventory.service;

import com.dailymarket.inventory.domain.ReservationStatus;
import com.dailymarket.inventory.domain.StockReservation;
import com.dailymarket.inventory.repository.InventorySettingsRepository;
import com.dailymarket.inventory.repository.StockCommands;
import com.dailymarket.inventory.repository.StockCommands.Candidate;
import com.dailymarket.inventory.repository.StockLevelRepository;
import com.dailymarket.inventory.repository.StockReservationRepository;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.InventoryEvents.StockReservationFailedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderCreatedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderLine;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock reservations for orders (saga step after order.placed):
 * <ul>
 *   <li>reserve: every line or nothing. Each line takes one stock level (most available store first) with an atomic
 *       conditional UPDATE (and its flash-sale bucket when the level has buckets). If a line can't be served, what
 *       was taken is released and reservation.failed is published.</li>
 *   <li>commit (order confirmed): reserved → sold, a 'sale' movement per line.</li>
 *   <li>release (order canceled, or the hold expired): held → counters back; committed → stock returned ('return').</li>
 * </ul>
 */
@Service
public class ReservationService {

    private static final Logger log = LoggerFactory.getLogger(ReservationService.class);

    private final StockCommands commands;
    private final StockReservationRepository reservations;
    private final StockLevelRepository levels;
    private final InventorySettingsRepository settings;
    private final StockChangePublisher publisher;
    private final OutboxPublisher outbox;
    private final Clock clock;

    public ReservationService(StockCommands commands, StockReservationRepository reservations, StockLevelRepository levels,
                              InventorySettingsRepository settings, StockChangePublisher publisher, OutboxPublisher outbox,
                              Clock clock) {
        this.commands = commands;
        this.reservations = reservations;
        this.levels = levels;
        this.settings = settings;
        this.publisher = publisher;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** One line's hold. */
    record Taken(OrderLine line, long levelId, Integer bucket, int quantity) {}

    /** What a line needs: units of the pack variant, or grams of the weighed pool (variant null). */
    static Long stockVariant(OrderLine l) {
        return l.soldByWeight() ? null : l.variantId();
    }

    static int need(OrderLine l) {
        if (l.soldByWeight()) return l.estGrams() == null ? 0 : l.estGrams();
        return l.quantity();
    }

    /**
     * order_item_id is NOT NULL UNIQUE but the order.placed event carries lineNo, not the order item id: use a
     * deterministic surrogate so retries can never double-reserve.
     */
    static long orderItemKey(long orderId, int lineNo) {
        return orderId * 1000L + lineNo;
    }

    /** @return true if every line was reserved. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean reserve(OrderCreatedEvent e) {
        if (reservations.existsByOrderId(e.orderId())) {
            log.info("Order {} already has reservations; skipping", e.orderNumber());
            return true;
        }
        List<OrderLine> items = e.items() == null ? List.of() : e.items();
        Set<Long> productIds = new LinkedHashSet<>();
        items.forEach(i -> productIds.add(i.productId()));
        StockChangePublisher.Before before = publisher.before(productIds);

        List<Taken> taken = new ArrayList<>();
        List<StockReservationFailedEvent.ShortLine> shorts = new ArrayList<>();
        for (OrderLine line : items) {
            int need = need(line);
            if (need <= 0) continue;
            List<Candidate> candidates = commands.candidates(line.productId(), stockVariant(line));
            Taken t = null;
            for (Candidate c : candidates) {
                if (c.available() < need) break;   // sorted by available desc: nobody else has enough
                t = tryReserve(line, c, need, e.orderId());
                if (t != null) break;
            }
            if (t == null) {
                int available = candidates.stream().mapToInt(c -> Math.max(0, c.available())).sum();
                shorts.add(new StockReservationFailedEvent.ShortLine(line.productId(), line.variantId(),
                        BigDecimal.valueOf(need), BigDecimal.valueOf(available)));
            } else {
                taken.add(t);
            }
        }

        if (!shorts.isEmpty()) {
            for (Taken t : taken) undo(t);
            outbox.publish("order", e.orderId(), EventTypes.STOCK_RESERVATION_FAILED,
                    new StockReservationFailedEvent(e.orderId(), e.orderNumber(), shorts, clock.instant()));
            log.info("Order {}: {} line(s) out of stock, reservation failed", e.orderNumber(), shorts.size());
            return false;
        }

        OffsetDateTime expires = OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)
                .plusMinutes(settings.current().getReservationMinutes());
        for (Taken t : taken) {
            StockReservation r = new StockReservation();
            r.setStockLevelId(t.levelId());
            r.setOrderId(e.orderId());
            r.setOrderItemId(orderItemKey(e.orderId(), t.line().lineNo()));
            r.setBucketNumber(t.bucket() == null ? null : t.bucket().shortValue());
            r.setQuantity(t.quantity());
            r.setStatus(ReservationStatus.HELD);
            r.setExpiresAt(expires);
            reservations.save(r);
        }
        publisher.after(productIds, before, Map.of());
        return true;
    }

    private Taken tryReserve(OrderLine line, Candidate c, int need, long orderId) {
        if (c.bucketCount() <= 1) {
            return commands.reserveLevel(c.levelId(), need) ? new Taken(line, c.levelId(), null, need) : null;
        }
        int n = c.bucketCount();
        int start = Math.floorMod(Long.hashCode(orderId), n);
        for (int k = 0; k < n; k++) {
            int b = (start + k) % n;
            if (commands.reserveBucket(c.levelId(), b, need)) {
                if (commands.reserveLevel(c.levelId(), need)) return new Taken(line, c.levelId(), b, need);
                commands.releaseBucket(c.levelId(), b, need);
                return null;
            }
        }
        return null;
    }

    private void undo(Taken t) {
        commands.releaseLevel(t.levelId(), t.quantity());
        if (t.bucket() != null) commands.releaseBucket(t.levelId(), t.bucket(), t.quantity());
    }

    /** Order confirmed (payment authorised): held → committed, stock leaves the shelf. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int commit(long orderId, String orderNumber) {
        List<StockReservation> held = reservations.lockByOrder(orderId, EnumSet.of(ReservationStatus.HELD));
        if (held.isEmpty()) return 0;
        Set<Long> productIds = productIds(held);
        StockChangePublisher.Before before = publisher.before(productIds);
        for (StockReservation r : held) {
            Integer after = commands.commitLevel(r.getStockLevelId(), r.getQuantity());
            if (after == null) {
                log.warn("Reservation {} of order {} could not be committed (counters out of sync)", r.getId(), orderNumber);
                continue;
            }
            if (r.getBucketNumber() != null) commands.commitBucket(r.getStockLevelId(), r.getBucketNumber(), r.getQuantity());
            commands.movement(r.getStockLevelId(), -r.getQuantity(), after, "sale", "Order confirmed", orderNumber, null);
            r.setStatus(ReservationStatus.COMMITTED);
        }
        publisher.after(productIds, before, Map.of());
        return held.size();
    }

    /** Order canceled: give everything back. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int release(long orderId, String orderNumber) {
        List<StockReservation> open = reservations.lockByOrder(orderId, EnumSet.of(ReservationStatus.HELD, ReservationStatus.COMMITTED));
        return releaseAll(open, orderNumber);
    }

    /** Expired holds (scheduled sweep). */
    @Transactional
    public int releaseExpired(int limit) {
        return releaseAll(reservations.lockExpired(limit), null);
    }

    private int releaseAll(List<StockReservation> open, String orderNumber) {
        if (open.isEmpty()) return 0;
        Set<Long> productIds = productIds(open);
        StockChangePublisher.Before before = publisher.before(productIds);
        for (StockReservation r : open) {
            if (r.getStatus() == ReservationStatus.HELD) {
                commands.releaseLevel(r.getStockLevelId(), r.getQuantity());
                if (r.getBucketNumber() != null) commands.releaseBucket(r.getStockLevelId(), r.getBucketNumber(), r.getQuantity());
            } else if (r.getStatus() == ReservationStatus.COMMITTED) {
                Integer after = commands.addOnHand(r.getStockLevelId(), r.getQuantity());
                if (r.getBucketNumber() != null) commands.returnToBucket(r.getStockLevelId(), r.getBucketNumber(), r.getQuantity());
                if (after != null) {
                    commands.movement(r.getStockLevelId(), r.getQuantity(), after, "return", "Order canceled", orderNumber, null);
                }
            }
            r.setStatus(ReservationStatus.RELEASED);
        }
        publisher.after(productIds, before, Map.of());
        return open.size();
    }

    private Set<Long> productIds(List<StockReservation> rs) {
        Set<Long> ids = new LinkedHashSet<>();
        for (StockReservation r : rs) levels.findById(r.getStockLevelId()).ifPresent(l -> ids.add(l.getProductId()));
        return ids;
    }
}
