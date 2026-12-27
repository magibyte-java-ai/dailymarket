package com.dailymarket.review.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.dailymarket.platform.events.OrderEvents.OrderDeliveredEvent;
import com.dailymarket.review.repository.ReviewCommentRepository;
import com.dailymarket.review.repository.ReviewPurchaseRepository;
import com.dailymarket.review.repository.ReviewRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReviewEventsServiceTest {

    @Mock ReviewRepository reviews;
    @Mock ReviewCommentRepository comments;
    @Mock ReviewPurchaseRepository purchases;
    @InjectMocks ReviewEventsService service;

    @Test
    void deliveredProductsAreRememberedAndExistingReviewsVerified() {
        Instant at = Instant.parse("2026-12-01T10:00:00Z");
        service.onOrderDelivered(new OrderDeliveredEvent(77L, "DM-888801", 1L, BigDecimal.TEN, 10, List.of(5L, 6L), at));
        verify(purchases).recordDelivered(1L, List.of(5L, 6L), 77L, at);
        verify(reviews).markVerified(1L, List.of(5L, 6L), 77L);
    }

    @Test
    void guestOrdersAreIgnored() {
        service.onOrderDelivered(new OrderDeliveredEvent(77L, "DM-888801", null, BigDecimal.TEN, 0, List.of(5L), Instant.EPOCH));
        verify(purchases, never()).recordDelivered(any(), anyList(), any(), any());
    }
}
