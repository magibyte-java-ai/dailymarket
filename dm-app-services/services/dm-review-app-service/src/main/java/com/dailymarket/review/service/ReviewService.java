package com.dailymarket.review.service;

import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.ReviewEvents.ReviewChangedEvent;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.review.client.CatalogClient;
import com.dailymarket.review.client.ProductResolver;
import com.dailymarket.review.domain.ProductReviewSummary;
import com.dailymarket.review.domain.Review;
import com.dailymarket.review.domain.ReviewCard;
import com.dailymarket.review.domain.ReviewComment;
import com.dailymarket.review.domain.ReviewPhoto;
import com.dailymarket.review.domain.ReviewStatus;
import com.dailymarket.review.dto.ReviewDtos;
import com.dailymarket.review.dto.ReviewDtos.CommentRequest;
import com.dailymarket.review.dto.ReviewDtos.CommentView;
import com.dailymarket.review.dto.ReviewDtos.CreateReviewRequest;
import com.dailymarket.review.dto.ReviewDtos.HelpfulResult;
import com.dailymarket.review.dto.ReviewDtos.ProductReviews;
import com.dailymarket.review.dto.ReviewDtos.ReviewResult;
import com.dailymarket.review.dto.ReviewDtos.ReviewView;
import com.dailymarket.review.dto.ReviewDtos.Summary;
import com.dailymarket.review.dto.ReviewDtos.SummaryView;
import com.dailymarket.review.dto.ReviewDtos.UpdateReviewRequest;
import com.dailymarket.review.mapper.ReviewMapper;
import com.dailymarket.review.repository.ProductReviewSummaryRepository;
import com.dailymarket.review.repository.ReviewCardRepository;
import com.dailymarket.review.repository.ReviewCommentRepository;
import com.dailymarket.review.repository.ReviewPhotoRepository;
import com.dailymarket.review.repository.ReviewPurchaseRepository;
import com.dailymarket.review.repository.ReviewRepository;
import com.dailymarket.review.repository.ReviewVoteRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Storefront reviews: list with summary, write/edit, helpful votes, comments; plus the internal summaries. */
@Service
public class ReviewService {

    static final Set<String> LANGUAGES = Set.of("en", "zh", "ms");

    private final ReviewRepository reviews;
    private final ReviewCardRepository cards;
    private final ReviewPhotoRepository photos;
    private final ReviewCommentRepository comments;
    private final ReviewVoteRepository votes;
    private final ProductReviewSummaryRepository summaries;
    private final ReviewPurchaseRepository purchases;
    private final ProductResolver products;
    private final ReviewAssembler assembler;
    private final ReviewMapper mapper;
    private final OutboxPublisher outbox;
    private final EntityManager em;
    private final Clock clock;

    public ReviewService(ReviewRepository reviews, ReviewCardRepository cards, ReviewPhotoRepository photos,
                         ReviewCommentRepository comments, ReviewVoteRepository votes, ProductReviewSummaryRepository summaries,
                         ReviewPurchaseRepository purchases, ProductResolver products, ReviewAssembler assembler, ReviewMapper mapper,
                         OutboxPublisher outbox, EntityManager em, Clock clock) {
        this.reviews = reviews;
        this.cards = cards;
        this.photos = photos;
        this.comments = comments;
        this.votes = votes;
        this.summaries = summaries;
        this.purchases = purchases;
        this.products = products;
        this.assembler = assembler;
        this.mapper = mapper;
        this.outbox = outbox;
        this.em = em;
        this.clock = clock;
    }

    /**
     * c:&lt;customer id&gt; for customers, g:&lt;guest id&gt; for guests (the X-Device-Id header, else X-Cart-Id),
     * null when neither.
     */
    public static String voterKey(CurrentUser user, String guestId) {
        if (user.isAuthenticated()) return "c:" + user.userId();
        if (guestId != null && !guestId.isBlank()) return "g:" + guestId.trim();
        return null;
    }

    /** recent (default, also for unknown values, as the mock does), helpful, high, low; ties go to the newest. */
    static Sort sort(String sort) {
        Sort recent = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        return switch (sort == null ? "recent" : sort) {
            case "helpful" -> Sort.by(Sort.Order.desc("helpfulCount")).and(recent);
            case "high" -> Sort.by(Sort.Order.desc("rating")).and(recent);
            case "low" -> Sort.by(Sort.Order.asc("rating")).and(recent);
            default -> recent;
        };
    }

    // ------------------------------------------------------------------ read

    @Transactional(readOnly = true)
    public ProductReviewsPage productReviews(String slug, String sort, Integer stars, boolean withPhotos, int page, int pageSize,
                                             CurrentUser user, String guestId) {
        if (stars != null && (stars < 1 || stars > 5)) stars = null;     // the mock ignores anything but 1..5
        CatalogClient.ProductRef product = products.bySlug(slug);
        Long productId = product.productId();
        Page<ReviewCard> result = cards.productPage(productId, ReviewStatus.PUBLISHED, stars == null ? null : stars.shortValue(),
                withPhotos, PageRequest.of(Math.max(page, 1) - 1, Math.min(Math.max(pageSize, 1), 50), sort(sort)));
        Long viewer = user.isCustomer() ? user.userId() : null;
        String key = voterKey(user, guestId);
        String canonical = product.slug() != null ? product.slug() : slug;
        Function<Long, String> slugs = id -> canonical;
        List<ReviewView> items = assembler.views(result.getContent(), slugs, viewer, key);

        ReviewView mine = null;
        if (viewer != null) {
            mine = cards.findByProductIdAndCustomerId(productId, viewer)
                    .map(c -> assembler.views(List.of(c), slugs, viewer, key).getFirst()).orElse(null);
        }
        // verifiedBuyer: the customer received this product in a delivered order (review_purchases), as the mock's hasReceived
        boolean verifiedBuyer = viewer != null && ((mine != null && mine.verified()) || purchases.orderFor(viewer, productId).isPresent());
        return new ProductReviewsPage(
                new ProductReviews(summary(productId), items, mine, viewer != null && mine == null, verifiedBuyer), result);
    }

    /** The response body plus the page (for meta). */
    public record ProductReviewsPage(ProductReviews body, Page<?> page) {}

    @Transactional(readOnly = true)
    public Summary summary(Long productId) {
        return SummaryMath.toApi(summaries.findById(productId).orElse(SummaryMath.empty(productId)));
    }

    @Transactional(readOnly = true)
    public List<SummaryView> summaries(List<Long> productIds) {
        Map<Long, ProductReviewSummary> found = summaries.findByProductIdIn(productIds).stream()
                .collect(Collectors.toMap(ProductReviewSummary::getProductId, Function.identity()));
        return productIds.stream().distinct().map(id -> SummaryMath.toInternal(found.getOrDefault(id, SummaryMath.empty(id)))).toList();
    }

    /** Internal: the latest published reviews of a product (catalog GraphQL). productId is the slug when catalog answers. */
    @Transactional(readOnly = true)
    public List<ReviewView> latest(long productId, int limit) {
        List<ReviewCard> list = cards.findByProductIdAndStatus(productId, ReviewStatus.PUBLISHED,
                PageRequest.of(0, Math.min(Math.max(limit, 1), 50), sort("recent")));
        if (list.isEmpty()) return List.of();
        Map<Long, CatalogClient.ProductRef> refs = products.byIds(List.of(productId));
        return assembler.views(list, id -> refs.containsKey(id) && refs.get(id).slug() != null ? refs.get(id).slug() : String.valueOf(id), null, null);
    }

    // ------------------------------------------------------------------ write

    @Transactional
    public ReviewResult create(String slug, CurrentUser user, CreateReviewRequest req, String language) {
        Long customerId = user.requireCustomerId();
        Long productId = products.bySlug(slug).productId();
        if (reviews.findByProductIdAndCustomerId(productId, customerId).isPresent()) {
            throw ApiException.conflict("ALREADY_REVIEWED", "You already reviewed this product. Edit your review instead.");
        }
        Review r = new Review();
        r.setProductId(productId);
        r.setCustomerId(customerId);
        r.setAuthorName(SummaryMath.authorName(user.name()));
        r.setRating(req.rating().shortValue());
        r.setTitle(blankToNull(req.title()));
        r.setBody(reviewText(req.text()));
        r.setLanguageCode(language(language));
        r.setOrderId(purchases.orderFor(customerId, productId).orElse(null));   // delivered before → "Verified purchase"
        r = reviews.saveAndFlush(r);            // the unique constraint is the final ALREADY_REVIEWED guard
        savePhotos(r.getId(), req.photos());
        return changed(r, "created", slug, user);
    }

    @Transactional
    public ReviewResult update(String reviewId, CurrentUser user, UpdateReviewRequest req) {
        Long customerId = user.requireCustomerId();
        Review r = find(reviewId);
        if (!r.getCustomerId().equals(customerId)) throw ApiException.forbidden("You can only edit your own review.");
        if (req.rating() != null) r.setRating(req.rating().shortValue());
        if (req.title() != null) r.setTitle(blankToNull(req.title()));
        if (req.text() != null) r.setBody(reviewText(req.text()));
        if (r.getOrderId() == null) purchases.orderFor(customerId, r.getProductId()).ifPresent(r::setOrderId);
        if (req.photos() != null) {
            photos.deleteByReviewId(r.getId());
            savePhotos(r.getId(), req.photos());
        }
        reviews.saveAndFlush(r);
        return changed(r, "updated", null, user);
    }

    @Transactional
    public HelpfulResult helpful(String reviewId, CurrentUser user, String guestId) {
        Review r = find(reviewId);
        if (r.getStatus() != ReviewStatus.PUBLISHED) throw ApiException.notFound("Review", reviewId);
        String key = voterKey(user, guestId);
        if (key == null) throw ApiException.validation("device", "Missing X-Device-Id header");
        votes.insert(r.getId(), key);          // PK → ALREADY_VOTED (409), trigger → OWN_REVIEW (422)
        return new HelpfulResult(r.getPublicId().toString(), votes.countByReviewId(r.getId()), true);
    }

    @Transactional
    public CommentView comment(String reviewId, CurrentUser user, CommentRequest req) {
        Review r = find(reviewId);
        if (r.getStatus() != ReviewStatus.PUBLISHED) throw ApiException.notFound("Review", reviewId);
        ReviewComment c = new ReviewComment();
        c.setReviewId(r.getId());
        c.setAuthorType(user.isAdmin() ? "staff" : "customer");
        c.setAuthorId(user.requireUserId());
        c.setAuthorName(user.isAdmin() ? "DailyMarket" : SummaryMath.authorName(user.name()));
        String text = req.text().trim();
        if (text.length() < 2) throw ApiException.validation("text", "Write a comment first.");
        c.setBody(text);
        return mapper.toView(comments.saveAndFlush(c));
    }

    // ------------------------------------------------------------------ helpers

    Review find(String reviewId) {
        return reviews.findByPublicId(parseId(reviewId)).orElseThrow(() -> ApiException.notFound("Review", reviewId));
    }

    static UUID parseId(String id) {
        String raw = id == null ? "" : id.trim();
        if (raw.startsWith("rev_")) raw = raw.substring(4);
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            throw ApiException.notFound("Review", id);
        }
    }

    private void savePhotos(Long reviewId, List<String> urls) {
        if (urls == null) return;
        List<String> list = urls.stream().filter(u -> u != null && !u.isBlank()).map(String::trim).distinct().toList();
        int max = Math.min(ReviewPhoto.MAX, ReviewDtos.MAX_PHOTOS);
        for (int i = 0; i < list.size() && i < max; i++) photos.save(new ReviewPhoto(reviewId, i, list.get(i)));
        photos.flush();
    }

    /** Publishes review.changed + summary.changed (recomputed from the view) and returns the fresh card. */
    ReviewResult changed(Review r, String change, String slug, CurrentUser viewer) {
        Instant now = clock.instant();
        outbox.publish("review", r.getProductId(), EventTypes.REVIEW_CHANGED,
                new ReviewChangedEvent(r.getId(), r.getProductId(), r.getCustomerId(), change, now));
        em.flush();
        em.clear();                                       // re-read the views after the change
        ProductReviewSummary s = summaries.findById(r.getProductId()).orElse(SummaryMath.empty(r.getProductId()));
        outbox.publish("review", r.getProductId(), EventTypes.REVIEW_SUMMARY_CHANGED, SummaryMath.toEvent(s, now));
        ReviewView view = cards.findById(r.getId()).map(c -> {
            String productSlug = slug != null ? slug : products.byIds(List.of(r.getProductId())).entrySet().stream()
                    .findFirst().map(e -> e.getValue().slug()).orElse(String.valueOf(r.getProductId()));
            return assembler.views(List.of(c), id -> productSlug, viewer.isCustomer() ? viewer.userId() : null, voterKey(viewer, null)).getFirst();
        }).orElse(null);
        return new ReviewResult(view, SummaryMath.toApi(s));
    }

    /** Publishes the events for a change made by staff (no card needed). */
    void changedByStaff(Review r, String change) {
        Instant now = clock.instant();
        outbox.publish("review", r.getProductId(), EventTypes.REVIEW_CHANGED,
                new ReviewChangedEvent(r.getId(), r.getProductId(), r.getCustomerId(), change, now));
        em.flush();
        em.clear();
        ProductReviewSummary s = summaries.findById(r.getProductId()).orElse(SummaryMath.empty(r.getProductId()));
        outbox.publish("review", r.getProductId(), EventTypes.REVIEW_SUMMARY_CHANGED, SummaryMath.toEvent(s, now));
    }

    static String language(String acceptLanguage) {
        if (acceptLanguage == null || acceptLanguage.isBlank()) return "en";
        String lang = acceptLanguage.trim().substring(0, Math.min(2, acceptLanguage.trim().length())).toLowerCase(Locale.ROOT);
        return LANGUAGES.contains(lang) ? lang : "en";
    }

    /** The trimmed body; checked after trimming so "a        " can't pass as 10 characters. */
    static String reviewText(String text) {
        String t = text == null ? "" : text.trim();
        if (t.length() < 10) throw ApiException.validation("text", "Write at least 10 characters.");
        return t;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}