package com.dailymarket.review.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.review.client.CatalogClient;
import com.dailymarket.review.client.ProductResolver;
import com.dailymarket.review.domain.Review;
import com.dailymarket.review.domain.ReviewStatus;
import com.dailymarket.review.dto.ReviewDtos.CreateReviewRequest;
import com.dailymarket.review.dto.ReviewDtos.UpdateReviewRequest;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.dailymarket.review.repository.ProductReviewSummaryRepository;
import com.dailymarket.review.repository.ReviewCardRepository;
import com.dailymarket.review.repository.ReviewPurchaseRepository;
import com.dailymarket.review.repository.ReviewRepository;
import com.dailymarket.review.repository.ReviewVoteRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReviewServiceTest {

    @Mock ReviewRepository reviews;
    @Mock ReviewVoteRepository votes;
    @Mock ProductResolver products;
    @Mock(answer = Answers.RETURNS_DEEP_STUBS) jakarta.persistence.EntityManager em;
    @Mock ReviewPurchaseRepository purchases;
    @Mock ReviewCardRepository cards;
    @Mock ProductReviewSummaryRepository summaries;
    @Mock ReviewAssembler assembler;
    @Mock OutboxPublisher outbox;
    @Mock Clock clock;
    @InjectMocks ReviewService service;

    private static CurrentUser customer(long id) {
        return new CurrentUser(id, null, "John Daily", Set.of("CUSTOMER"), Set.of());
    }

    @Test
    void secondReviewOfAProductIsRefused() {
        when(products.bySlug("wild-grouper")).thenReturn(GROUPER);
        when(reviews.findByProductIdAndCustomerId(1L, 1L)).thenReturn(Optional.of(new Review()));

        assertThatThrownBy(() -> service.create("wild-grouper", customer(1), new CreateReviewRequest(5, null, "Very fresh indeed", null), "en"))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("ALREADY_REVIEWED");
        verify(reviews, never()).saveAndFlush(any());
    }

    @Test
    void onlyTheAuthorCanEdit() {
        Review r = new Review();
        r.setCustomerId(2L);
        UUID id = r.getPublicId();
        when(reviews.findByPublicId(id)).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> service.update(id.toString(), customer(1), new UpdateReviewRequest(4, null, null, null)))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("FORBIDDEN");
    }

    @Test
    void guestsVoteWithTheirCartAndNeedOne() {
        assertThat(ReviewService.voterKey(customer(7), "cart_1")).isEqualTo("c:7");
        assertThat(ReviewService.voterKey(CurrentUser.anonymous(), "cart_1")).isEqualTo("g:cart_1");
        assertThat(ReviewService.voterKey(CurrentUser.anonymous(), " ")).isNull();

        Review r = new Review();
        r.setId(5L);
        r.setStatus(ReviewStatus.PUBLISHED);
        when(reviews.findByPublicId(r.getPublicId())).thenReturn(Optional.of(r));
        assertThatThrownBy(() -> service.helpful("rev_" + r.getPublicId(), CurrentUser.anonymous(), null))
                .isInstanceOf(ApiException.class).extracting("fields").isEqualTo(java.util.Map.of("device", "Missing X-Device-Id header"));

        when(votes.countByReviewId(5L)).thenReturn(4L);
        var res = service.helpful(r.getPublicId().toString(), CurrentUser.anonymous(), "cart_1");
        verify(votes).insert(5L, "g:cart_1");
        assertThat(res.helpful()).isEqualTo(4);
    }

    @Test
    void hiddenReviewsCantBeVotedOn() {
        Review r = new Review();
        r.setStatus(ReviewStatus.HIDDEN);
        when(reviews.findByPublicId(r.getPublicId())).thenReturn(Optional.of(r));
        assertThatThrownBy(() -> service.helpful(r.getPublicId().toString(), customer(1), null))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("NOT_FOUND");
    }

    @Test
    void sortsAndLanguages() {
        assertThat(ReviewService.sort("low").getOrderFor("rating").isAscending()).isTrue();
        assertThat(ReviewService.sort(null).getOrderFor("createdAt").isDescending()).isTrue();
        assertThat(ReviewService.sort("stars").getOrderFor("createdAt").isDescending()).isTrue();   // unknown = recent, like the mock
        assertThat(ReviewService.language("zh-CN,zh;q=0.9")).isEqualTo("zh");
        assertThat(ReviewService.language("fr")).isEqualTo("en");
    }
    private static final CatalogClient.ProductRef GROUPER = new CatalogClient.ProductRef(1L, "wild-grouper", "Wild Grouper", "/img/g.jpg", true);

    @Test
    void verifiedBuyerMeansTheProductWasDelivered() {
        when(products.bySlug("wild-grouper")).thenReturn(GROUPER);
        when(cards.productPage(any(), any(), any(), anyBoolean(), any())).thenReturn(Page.empty());
        when(purchases.orderFor(1L, 1L)).thenReturn(Optional.of(77L));

        var mine = service.productReviews("wild-grouper", null, null, false, 1, 5, customer(1), null).body();
        assertThat(mine.verifiedBuyer()).isTrue();
        assertThat(mine.canReview()).isTrue();
        assertThat(mine.summary().average()).isEqualByComparingTo("0");

        var other = service.productReviews("wild-grouper", null, null, false, 1, 5, customer(2), null).body();
        assertThat(other.verifiedBuyer()).isFalse();
        var guest = service.productReviews("wild-grouper", null, null, false, 1, 5, CurrentUser.anonymous(), "dev-1").body();
        assertThat(guest.verifiedBuyer()).isFalse();
        assertThat(guest.canReview()).isFalse();
    }

    @Test
    void aReviewWrittenAfterDeliveryIsVerifiedAtOnce() {
        when(products.bySlug("wild-grouper")).thenReturn(GROUPER);
        when(reviews.findByProductIdAndCustomerId(1L, 1L)).thenReturn(Optional.empty());
        when(reviews.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(purchases.orderFor(1L, 1L)).thenReturn(Optional.of(77L));
        when(clock.instant()).thenReturn(Instant.EPOCH);

        service.create("wild-grouper", customer(1), new CreateReviewRequest(5, " Fresh ", "  Very fresh indeed  ", null), "ms");
        ArgumentCaptor<Review> saved = ArgumentCaptor.forClass(Review.class);
        verify(reviews).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getOrderId()).isEqualTo(77L);
        assertThat(saved.getValue().getBody()).isEqualTo("Very fresh indeed");
        assertThat(saved.getValue().getTitle()).isEqualTo("Fresh");
        assertThat(saved.getValue().getAuthorName()).isEqualTo("John D.");
    }

    @Test
    void paddedTextDoesNotCountAsTenCharacters() {
        assertThatThrownBy(() -> ReviewService.reviewText("ok        "))
                .isInstanceOf(ApiException.class).extracting("fields").isEqualTo(java.util.Map.of("text", "Write at least 10 characters."));
        assertThat(ReviewService.reviewText(" Lovely fish ")).isEqualTo("Lovely fish");
    }
}