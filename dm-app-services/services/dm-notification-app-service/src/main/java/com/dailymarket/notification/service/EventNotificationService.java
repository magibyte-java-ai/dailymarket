package com.dailymarket.notification.service;

import com.dailymarket.notification.client.OrderClient;
import com.dailymarket.notification.client.OrderClient.OrderRef;
import com.dailymarket.notification.domain.Channel;
import com.dailymarket.notification.domain.NotificationType;
import com.dailymarket.notification.service.NotificationDispatcher.DispatchRequest;
import com.dailymarket.platform.events.CareEvents.ClaimResolvedEvent;
import com.dailymarket.platform.events.DeliveryEvents.ShipmentUpdatedEvent;
import com.dailymarket.platform.events.IdentityEvents.UserRegisteredEvent;
import com.dailymarket.platform.events.LoyaltyEvents.ReferralRewardedEvent;
import com.dailymarket.platform.events.LoyaltyEvents.WalletChangedEvent;
import com.dailymarket.platform.events.NotificationRequestedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderCreatedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderStatusChangedEvent;
import com.dailymarket.platform.events.PaymentEvents.RefundCompletedEvent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns domain events into customer notifications (CONVENTIONS §5). Template codes come from
 * notification_templates; events without a seeded template carry English fallback text.
 * Every method runs inside the listener's transaction (after its inbox check).
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class EventNotificationService {

    private static final Logger log = LoggerFactory.getLogger(EventNotificationService.class);

    private final NotificationDispatcher dispatcher;
    private final OrderClient orders;

    public EventNotificationService(NotificationDispatcher dispatcher, OrderClient orders) {
        this.dispatcher = dispatcher;
        this.orders = orders;
    }

    /** notification.requested from any service. A dedupeKey makes the notification idempotent across producers' retries. */
    public void requested(UUID eventId, NotificationRequestedEvent e) {
        List<Channel> channels = e.channels() == null ? List.of() : e.channels().stream()
                .filter(c -> c != null && !c.isBlank() && !"in_app".equalsIgnoreCase(c)).map(Channel::of).toList();
        Map<String, String> params = e.params() == null ? Map.of() : e.params();
        if (e.customerId() == null) {
            int sent = dispatcher.sendDirect(e.templateCode(), params, channels, params.get("title"), params.get("body"));
            log.debug("Direct message {} sent on {} channel(s)", e.templateCode(), sent);
            return;
        }
        UUID source = e.dedupeKey() == null || e.dedupeKey().isBlank() ? eventId
                : UUID.nameUUIDFromBytes(e.dedupeKey().getBytes(StandardCharsets.UTF_8));
        String orderNumber = params.get("orderId");
        dispatcher.dispatch(new DispatchRequest(e.customerId(), e.templateCode(), NotificationType.fromTemplateCode(e.templateCode()),
                params, channels, source, orderNumber, params.getOrDefault("link", orderLink(orderNumber)), params.get("lang"),
                params.get("title"), params.get("body")));
    }

    public void userRegistered(UUID eventId, UserRegisteredEvent e) {
        String name = e.fullName() == null || e.fullName().isBlank() ? "there" : e.fullName().split(" ")[0];
        dispatcher.dispatch(new DispatchRequest(e.userId(), "user.welcome", NotificationType.PROMO, Map.of("name", name),
                List.of(), eventId, null, "/shop", e.language(),
                "Welcome to DailyMarket", "Hi {{name}}, your account is ready. Fresh groceries are a few taps away."));
    }

    public void orderPlaced(UUID eventId, OrderCreatedEvent e) {
        Map<String, String> params = Map.of("orderId", e.orderNumber(), "total", money(e.totals() == null ? null : e.totals().total()));
        order(eventId, e.customerId(), e.orderNumber(), "order.placed", params, "Order placed", "We received order {{orderId}} ({{total}}).");
    }

    /** confirmed, packed, delivered and canceled are announced; in_transit comes from the shipment (driver / pickup code). */
    public void orderStatusChanged(UUID eventId, OrderStatusChangedEvent e) {
        String to = e.toStatus() == null ? "" : e.toStatus();
        Map<String, String> params = new HashMap<>();
        params.put("orderId", e.orderNumber());
        switch (to) {
            case "confirmed" -> order(eventId, e.customerId(), e.orderNumber(), "order.confirmed", params, null, null);
            case "packed" -> {
                params.put("finalTotal", money(finalTotal(e.orderNumber())));
                order(eventId, e.customerId(), e.orderNumber(), "order.packed", params, null, null);
            }
            case "delivered" -> order(eventId, e.customerId(), e.orderNumber(), "order.delivered", params, null, null);
            case "canceled" -> {
                params.put("refundText", e.note() == null || e.note().isBlank() ? "Any payment taken will be refunded." : e.note());
                order(eventId, e.customerId(), e.orderNumber(), "order.canceled", params, null, null);
            }
            default -> log.debug("No notification for order {} → {}", e.orderNumber(), to);
        }
    }

    /** Shipment events carry no customer id: it comes from dm-order-app-service. */
    public void shipmentUpdated(UUID eventId, ShipmentUpdatedEvent e) {
        String status = e.status() == null ? "" : e.status();
        if (!List.of("out_for_delivery", "ready_for_pickup", "failed").contains(status)) return;
        OrderRef order = orders.byNumber(e.orderNumber());
        if (order == null || order.customerId() == null) {
            throw new IllegalArgumentException("Order " + e.orderNumber() + " has no customer");
        }
        Map<String, String> params = new HashMap<>();
        params.put("orderId", e.orderNumber());
        switch (status) {
            case "out_for_delivery" -> {
                params.put("driver", e.driverName() == null || e.driverName().isBlank() ? "our driver" : e.driverName());
                order(eventId, order.customerId(), e.orderNumber(), "order.out_for_delivery", params, null, null);
            }
            case "ready_for_pickup" -> {
                params.put("code", e.trackingNumber() == null ? "" : e.trackingNumber());
                order(eventId, order.customerId(), e.orderNumber(), "order.ready_for_pickup", params, null, null);
            }
            default -> order(eventId, order.customerId(), e.orderNumber(), "order.delivery_failed", params,
                    "Delivery attempt failed", "We couldn't deliver order {{orderId}}. We'll contact you to arrange another time.");
        }
    }

    public void refundCompleted(UUID eventId, RefundCompletedEvent e) {
        if (e.customerId() == null) return;
        Map<String, String> params = Map.of("orderId", e.orderNumber(), "amount", money(e.amount()),
                "destination", "wallet".equals(e.destination()) ? "DailyMarket wallet" : "original payment method");
        order(eventId, e.customerId(), e.orderNumber(), "refund.completed", params,
                "Refund completed", "We refunded {{amount}} for order {{orderId}} to your {{destination}}.");
    }

    public void claimResolved(UUID eventId, ClaimResolvedEvent e) {
        String reply = e.noteToCustomer() != null && !e.noteToCustomer().isBlank() ? e.noteToCustomer()
                : switch (e.decision() == null ? "" : e.decision()) {
                    case "approve" -> "Your report was approved.";
                    case "partial" -> "Your report was partly approved.";
                    case "reject" -> "We couldn't approve your report.";
                    default -> "Your report was reviewed.";
                };
        dispatcher.dispatch(new DispatchRequest(e.customerId(), "claim.resolved", NotificationType.ORDER,
                Map.of("claimId", e.claimNumber(), "reply", reply), List.of(), eventId, null, "/account/claims",
                null, "Problem report update", "{{claimId}}: {{reply}}"));
    }

    /** Only credits are announced (debits happen at checkout, where the customer already sees them). */
    public void walletChanged(UUID eventId, WalletChangedEvent e) {
        if (e.amount() == null || e.amount().signum() <= 0) return;
        dispatcher.dispatch(new DispatchRequest(e.customerId(), "wallet.credit", NotificationType.WALLET,
                Map.of("amount", money(e.amount()), "note", e.reason() == null ? "" : e.reason()), List.of(), eventId, null,
                "/account/rewards?tab=wallet", null, "Wallet credit", "{{amount}} was added to your wallet. {{note}}"));
    }

    public void referralRewarded(UUID eventId, ReferralRewardedEvent e) {
        dispatcher.dispatch(new DispatchRequest(e.referrerCustomerId(), "referral.rewarded", NotificationType.WALLET,
                Map.of("amount", money(e.amount())), List.of(), eventId, null, "/account/rewards?tab=wallet", null,
                "Referral reward", "You earned {{amount}} because a friend you invited completed their first order."));
    }

    private void order(UUID eventId, Long customerId, String orderNumber, String template, Map<String, String> params,
                       String fallbackTitle, String fallbackBody) {
        if (customerId == null) return;
        dispatcher.dispatch(new DispatchRequest(customerId, template, NotificationType.ORDER, params, List.of(), eventId,
                orderNumber, orderLink(orderNumber), null, fallbackTitle, fallbackBody));
    }

    private BigDecimal finalTotal(String orderNumber) {
        try {
            OrderRef ref = orders.byNumber(orderNumber);
            return ref == null ? null : ref.total();
        } catch (RuntimeException ex) {
            log.warn("Final total of {} unavailable: {}", orderNumber, ex.getMessage());
            return null;
        }
    }

    static String orderLink(String orderNumber) {
        return orderNumber == null ? null : "/account/orders/" + orderNumber;
    }

    static String money(BigDecimal amount) {
        return amount == null ? "" : "RM" + amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
