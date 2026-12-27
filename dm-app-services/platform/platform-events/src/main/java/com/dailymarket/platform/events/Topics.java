package com.dailymarket.platform.events;

/**
 * Kafka topic names: {@code dm.<service>.<event_type>.v<n>}.
 *
 * <p>Services never write to Kafka directly. They insert a row into their database's {@code outbox_events}
 * table in the same transaction as the business change; Debezium's Outbox Event Router publishes it to
 * {@code dm.<service>.<event_type>.v1} with the row's {@code aggregate_id} as the message key and its
 * {@code id} (the event id) in the {@code id} header. See {@code docker/debezium/}.
 *
 * <p>So the topic is fully determined by the producing service and the {@link EventTypes event type}.
 */
public final class Topics {
    private Topics() {}

    public static String of(String service, String eventType) {
        return "dm." + service + "." + eventType + ".v1";
    }

    // identity
    public static final String USER_REGISTERED = "dm.identity.user.registered.v1";
    public static final String ROLE_UPDATED = "dm.identity.role.updated.v1";
    // customer
    public static final String CUSTOMER_PROFILE_CHANGED = "dm.customer.profile.changed.v1";
    public static final String CUSTOMER_DELETED = "dm.customer.customer.deleted.v1";
    // catalog
    public static final String PRODUCT_CHANGED = "dm.catalog.product.changed.v1";
    public static final String CATEGORY_CHANGED = "dm.catalog.category.changed.v1";
    // content
    public static final String BANNER_CHANGED = "dm.content.banner.changed.v1";
    // pricing
    public static final String PROMOTION_CHANGED = "dm.pricing.promotion.changed.v1";
    public static final String COUPON_CHANGED = "dm.pricing.coupon.changed.v1";
    // inventory
    public static final String STOCK_CHANGED = "dm.inventory.stock.changed.v1";
    public static final String STOCK_RESTOCKED = "dm.inventory.stock.restocked.v1";
    public static final String STOCK_RESERVATION_FAILED = "dm.inventory.reservation.failed.v1";
    // order
    public static final String ORDER_PLACED = "dm.order.order.placed.v1";
    public static final String ORDER_STATUS_CHANGED = "dm.order.order.status_changed.v1";
    public static final String ORDER_ADJUSTED = "dm.order.order.adjusted.v1";
    public static final String ORDER_CANCELED = "dm.order.order.canceled.v1";
    public static final String ORDER_DELIVERED = "dm.order.order.delivered.v1";
    // payment
    public static final String PAYMENT_AUTHORIZED = "dm.payment.payment.authorized.v1";
    public static final String PAYMENT_FAILED = "dm.payment.payment.failed.v1";
    public static final String REFUND_COMPLETED = "dm.payment.refund.completed.v1";
    // loyalty
    public static final String WALLET_CHANGED = "dm.loyalty.wallet.changed.v1";
    public static final String POINTS_CHANGED = "dm.loyalty.points.changed.v1";
    public static final String REFERRAL_REWARDED = "dm.loyalty.referral.rewarded.v1";
    // delivery
    public static final String SHIPMENT_UPDATED = "dm.delivery.shipment.updated.v1";
    // review
    public static final String REVIEW_CHANGED = "dm.review.review.changed.v1";
    public static final String REVIEW_SUMMARY_CHANGED = "dm.review.summary.changed.v1";
    // care
    public static final String CLAIM_OPENED = "dm.care.claim.opened.v1";
    public static final String CLAIM_RESOLVED = "dm.care.claim.resolved.v1";
    // notification (any service may ask dm-notification-app-service to message a customer)
    public static final String NOTIFICATION_REQUESTED_PATTERN = "dm\\.[a-z]+\\.notification\\.requested\\.v1";
    // audit: every service publishes admin.action; dm-audit-app-service subscribes by pattern
    public static final String ADMIN_ACTION_PATTERN = "dm\\.[a-z]+\\.admin\\.action\\.v1";

    /** Dead-letter topic for a source topic (created by the platform's error handler). */
    public static String deadLetter(String topic) {
        return topic + ".DLT";
    }
}
