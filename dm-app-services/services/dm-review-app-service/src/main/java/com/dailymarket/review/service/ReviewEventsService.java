package com.dailymarket.review.service;

import com.dailymarket.platform.events.CustomerEvents.CustomerDeletedEvent;
import com.dailymarket.platform.events.OrderEvents.OrderDeliveredEvent;
import com.dailymarket.review.repository.ReviewCommentRepository;
import com.dailymarket.review.repository.ReviewPurchaseRepository;
import com.dailymarket.review.repository.ReviewRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ORDER_DELIVERED: the delivered (customer, product) pairs are remembered in review_purchases (V3), so a review written
 * later is verified at once and the product page can say verifiedBuyer; reviews the customer already wrote for these
 * products are marked verified too. Reviewing never requires a purchase (the prototype lets any customer review).
 * CUSTOMER_DELETED: author names on reviews and comments become "Former customer" (customer_id stays: NOT NULL).
 */
@Service
public class ReviewEventsService {

    public static final String ANONYMOUS = "Former customer";
    private static final Logger log = LoggerFactory.getLogger(ReviewEventsService.class);

    private final ReviewRepository reviews;
    private final ReviewCommentRepository comments;
    private final ReviewPurchaseRepository purchases;

    public ReviewEventsService(ReviewRepository reviews, ReviewCommentRepository comments, ReviewPurchaseRepository purchases) {
        this.reviews = reviews;
        this.comments = comments;
        this.purchases = purchases;
    }

    @Transactional
    public int onOrderDelivered(OrderDeliveredEvent e) {
        if (e.customerId() == null || e.productIds() == null || e.productIds().isEmpty()) return 0;
        int p = purchases.recordDelivered(e.customerId(), e.productIds(), e.orderId(), e.occurredAt());
        int n = reviews.markVerified(e.customerId(), e.productIds(), e.orderId());
        log.info("Order {} delivered: {} purchase(s) recorded, {} review(s) marked verified", e.orderNumber(), p, n);
        return n;
    }

    @Transactional
    public void onCustomerDeleted(CustomerDeletedEvent e) {
        int r = reviews.anonymise(e.customerId(), ANONYMOUS);
        int c = comments.anonymise(e.customerId(), ANONYMOUS);
        log.info("Customer {} deleted: anonymised {} review(s) and {} comment(s)", e.customerId(), r, c);
    }
}