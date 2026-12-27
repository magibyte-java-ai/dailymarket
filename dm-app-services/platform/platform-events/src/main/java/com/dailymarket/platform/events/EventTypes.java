package com.dailymarket.platform.events;

/** Values written to {@code outbox_events.event_type}. Together with the service name they form the topic. */
public final class EventTypes {
    private EventTypes() {}

    public static final String USER_REGISTERED = "user.registered";
    public static final String ROLE_UPDATED = "role.updated";
    public static final String CUSTOMER_PROFILE_CHANGED = "profile.changed";
    public static final String CUSTOMER_DELETED = "customer.deleted";
    public static final String PRODUCT_CHANGED = "product.changed";
    public static final String CATEGORY_CHANGED = "category.changed";
    public static final String BANNER_CHANGED = "banner.changed";
    public static final String PROMOTION_CHANGED = "promotion.changed";
    public static final String COUPON_CHANGED = "coupon.changed";
    public static final String STOCK_CHANGED = "stock.changed";
    public static final String STOCK_RESTOCKED = "stock.restocked";
    public static final String STOCK_RESERVATION_FAILED = "reservation.failed";
    public static final String ORDER_PLACED = "order.placed";
    public static final String ORDER_STATUS_CHANGED = "order.status_changed";
    public static final String ORDER_ADJUSTED = "order.adjusted";
    public static final String ORDER_CANCELED = "order.canceled";
    public static final String ORDER_DELIVERED = "order.delivered";
    public static final String PAYMENT_AUTHORIZED = "payment.authorized";
    public static final String PAYMENT_FAILED = "payment.failed";
    public static final String REFUND_COMPLETED = "refund.completed";
    public static final String WALLET_CHANGED = "wallet.changed";
    public static final String POINTS_CHANGED = "points.changed";
    public static final String REFERRAL_REWARDED = "referral.rewarded";
    public static final String SHIPMENT_UPDATED = "shipment.updated";
    public static final String REVIEW_CHANGED = "review.changed";
    public static final String REVIEW_SUMMARY_CHANGED = "summary.changed";
    public static final String CLAIM_OPENED = "claim.opened";
    public static final String CLAIM_RESOLVED = "claim.resolved";
    public static final String NOTIFICATION_REQUESTED = "notification.requested";
    public static final String ADMIN_ACTION = "admin.action";
}
