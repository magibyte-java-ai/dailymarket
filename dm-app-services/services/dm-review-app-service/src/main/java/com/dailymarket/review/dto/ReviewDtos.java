package com.dailymarket.review.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * Request and response records of dm-review-app-service. The contract is the frontend: src/api/types.ts (Review,
 * ReviewComment, ReviewSummary), src/features/reviews/types.ts and src/features/admin-catalog/types.ts (AdminReview,
 * ReviewsMeta), with the MSW handlers (mocks/handlers/reviews.ts, admin-content.ts) as the reference behaviour.
 */
public final class ReviewDtos {

    private ReviewDtos() {}

    /** Most photos on one review (frontend MAX_REVIEW_PHOTOS). */
    public static final int MAX_PHOTOS = 3;

    /** Review: the item shape of GET /products/:id/reviews and GET /internal/products/{id}/reviews. */
    @Builder
    public record ReviewView(String id, String productId, String author, int rating, String title, String text,
                             List<String> photos, OffsetDateTime date, boolean verified, long helpful, String status,
                             Reply reply, List<CommentView> comments, boolean mine, boolean votedHelpful) {}

    public record Reply(String text, OffsetDateTime at, String by) {}

    public record CommentView(String id, String author, String text, OffsetDateTime at, boolean staff) {}

    /** ReviewSummary { average (1 decimal), count, distribution: {"1": n, ..., "5": n}, withPhotos }. */
    public record Summary(BigDecimal average, long count, Map<String, Long> distribution, long withPhotos) {}

    /** GET /products/:id/reviews data (meta: page, pageSize, total of the filtered list). */
    public record ProductReviews(Summary summary, List<ReviewView> reviews, ReviewView myReview, boolean canReview, boolean verifiedBuyer) {}

    public record ReviewResult(ReviewView review, Summary summary) {}

    public record CreateReviewRequest(
            @NotNull(message = "Choose a star rating.") @Min(value = 1, message = "Choose a star rating.") @Max(value = 5, message = "Choose a star rating.") Integer rating,
            @Size(max = 120, message = "Keep the title under 120 characters.") String title,
            @NotBlank(message = "Write at least 10 characters.") @Size(min = 10, message = "Write at least 10 characters.")
            @Size(max = 4000, message = "Keep your review under 4000 characters.") String text,
            @Size(max = MAX_PHOTOS, message = "Add up to 3 photos.") List<@NotBlank @Size(max = 500) String> photos) {}

    public record UpdateReviewRequest(
            @Min(value = 1, message = "Choose a star rating.") @Max(value = 5, message = "Choose a star rating.") Integer rating,
            @Size(max = 120, message = "Keep the title under 120 characters.") String title,
            @Size(min = 10, message = "Write at least 10 characters.")
            @Size(max = 4000, message = "Keep your review under 4000 characters.") String text,
            @Size(max = MAX_PHOTOS, message = "Add up to 3 photos.") List<@NotBlank @Size(max = 500) String> photos) {}

    public record HelpfulResult(String id, long helpful, boolean votedHelpful) {}

    public record CommentRequest(
            @NotBlank(message = "Write a comment first.") @Size(min = 2, message = "Write a comment first.")
            @Size(max = 500, message = "Keep comments under 500 characters.") String text) {}

    public record PhotoUpload(String url, Integer width, Integer height) {}

    // ---- admin

    /** AdminReview: the review plus the product's name and image (and whether it still needs a store reply). */
    public record AdminReviewView(@JsonUnwrapped ReviewView review, String productName, String productImage, boolean needsReply) {}

    /** ReviewsMeta.counts: the filter chips and stat cards (whole table, not the filtered list). */
    public record ReviewCounts(long all, long published, BigDecimal average, long unreplied, long low, long photos, long hidden) {}

    public record AdminReviewsMeta(int page, int pageSize, long total, ReviewCounts counts) {}

    /** GET /admin/reviews envelope: { data: AdminReview[], meta: ReviewsMeta }. */
    public record AdminReviewsPage(List<AdminReviewView> data, AdminReviewsMeta meta) {}

    public record AdminStatusRequest(
            @NotBlank(message = "Status must be published or hidden.")
            @Pattern(regexp = "published|hidden", message = "Status must be published or hidden.") String status) {}

    /** Empty text removes the reply. */
    public record ReplyRequest(@Size(max = 600, message = "Up to 600 characters.") String text) {}

    // ---- internal (CONVENTIONS section 4)

    public record SummariesRequest(@NotEmpty @Size(max = 500) List<@NotNull Long> productIds) {}

    public record SummaryView(Long productId, long reviewCount, BigDecimal averageRating, Map<String, Integer> distribution, int withMedia) {}
}
