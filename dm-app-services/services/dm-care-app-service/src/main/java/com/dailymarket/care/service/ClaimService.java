package com.dailymarket.care.service;

import com.dailymarket.care.client.OrderClient;
import com.dailymarket.care.domain.Claim;
import com.dailymarket.care.domain.ClaimItem;
import com.dailymarket.care.domain.ClaimOverview;
import com.dailymarket.care.domain.ClaimPhoto;
import com.dailymarket.care.dto.CareDtos.ClaimView;
import com.dailymarket.care.dto.CareDtos.CreateClaimRequest;
import com.dailymarket.care.repository.ClaimItemRepository;
import com.dailymarket.care.repository.ClaimOverviewRepository;
import com.dailymarket.care.repository.ClaimPhotoRepository;
import com.dailymarket.care.repository.ClaimRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.CareEvents.ClaimOpenedEvent;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.dailymarket.platform.security.CurrentUser;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** claims.create and claims.mine. */
@Service
public class ClaimService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final OrderClient orders;
    private final ClaimRepository claims;
    private final ClaimItemRepository items;
    private final ClaimPhotoRepository photos;
    private final ClaimOverviewRepository overviews;
    private final ClaimViews views;
    private final OutboxPublisher outbox;
    private final Clock clock;

    public ClaimService(OrderClient orders, ClaimRepository claims, ClaimItemRepository items, ClaimPhotoRepository photos,
                        ClaimOverviewRepository overviews, ClaimViews views, OutboxPublisher outbox, Clock clock) {
        this.orders = orders;
        this.claims = claims;
        this.items = items;
        this.photos = photos;
        this.overviews = overviews;
        this.views = views;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Transactional
    public ClaimView create(String orderNumber, CurrentUser user, CreateClaimRequest req) {
        long customerId = user.requireCustomerId();
        OrderClient.OrderView order = orders.find(orderNumber).orElseThrow(() -> ApiException.notFound("Order", orderNumber));
        OffsetDateTime now = OffsetDateTime.now(clock);
        ClaimRules.checkEligible(order, customerId, now);
        List<ClaimItem> lines = ClaimRules.items(order, req.items(), reported(order.orderId()));

        Claim c = new Claim();
        c.setClaimNumber(newClaimNumber());
        c.setOrderId(order.orderId());
        c.setOrderNumber(order.orderNumber());
        c.setCustomerId(customerId);
        c.setCustomerName(user.name() == null || user.name().isBlank() ? "Customer " + customerId : user.name());
        c.setRequestedResolution(req.resolution());
        c.setNote(ClaimRules.note(req.note()));
        c.setOrderDeliveredAt(order.deliveredAt());
        c = claims.save(c);
        for (ClaimItem i : lines) {
            i.setClaimId(c.getId());
            items.save(i);
        }
        List<String> urls = ClaimRules.photos(req.photos());
        for (int i = 0; i < urls.size(); i++) photos.save(new ClaimPhoto(c.getId(), i, urls.get(i)));
        claims.flush();                               // chk_claims_window is the final guard (→ WINDOW_CLOSED)
        outbox.publish("claim", c.getId(), EventTypes.CLAIM_OPENED,
                new ClaimOpenedEvent(c.getId(), c.getClaimNumber(), c.getOrderId(), customerId, clock.instant()));

        Long id = c.getId();
        ClaimOverview o = id == null ? null : overviews.findById(id).orElse(null);
        if (o != null) return ClaimViews.customer(o, lines.stream().map(ClaimViews::item).toList(), urls);
        // the view row is always there after the flush; this only matters for unit tests with mocked repositories
        var amount = lines.stream().map(ClaimItem::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ClaimView(c.getClaimNumber(), c.getOrderNumber(), "open", lines.stream().map(ClaimViews::item).toList(),
                c.getNote() == null ? "" : c.getNote(), urls, c.getRequestedResolution(), amount, BigDecimal.ZERO.setScale(2),
                null, c.getCreatedAt() == null ? now : c.getCreatedAt(), null);
    }

    /** Quantities already reported per order line (claims of this order that weren't rejected). */
    private Map<Integer, Integer> reported(Long orderId) {
        Map<Integer, Integer> out = new HashMap<>();
        if (orderId == null) return out;
        for (Object[] row : items.reportedQuantities(orderId)) {
            out.put(((Number) row[0]).intValue(), ((Number) row[1]).intValue());
        }
        return out;
    }

    /** claims.mine, newest first; ?orderId=DM-… narrows to one order. */
    @Transactional(readOnly = true)
    public List<ClaimView> mine(CurrentUser user, String orderNumber) {
        long customerId = user.requireCustomerId();
        List<ClaimOverview> rows = orderNumber == null || orderNumber.isBlank()
                ? overviews.findByCustomerIdOrderByCreatedAtDesc(customerId)
                : overviews.findMineForOrder(customerId, orderNumber.trim());
        return views.customer(rows);
    }

    private String newClaimNumber() {
        for (int i = 0; i < 5; i++) {
            String n = "CLM-" + (100000 + RANDOM.nextInt(900000)) + (i > 1 ? String.valueOf(RANDOM.nextInt(10)) : "");
            if (!claims.claimNumberTaken(n)) return n;
        }
        return "CLM-" + System.currentTimeMillis();
    }
}
