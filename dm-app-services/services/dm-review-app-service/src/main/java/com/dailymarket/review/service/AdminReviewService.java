package com.dailymarket.review.service;

import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.PageQuery;
import com.dailymarket.review.client.CatalogClient;
import com.dailymarket.review.client.ProductResolver;
import com.dailymarket.review.domain.Review;
import com.dailymarket.review.domain.ReviewCard;
import com.dailymarket.review.domain.ReviewComment;
import com.dailymarket.review.domain.ReviewPhoto;
import com.dailymarket.review.domain.ReviewReply;
import com.dailymarket.review.domain.ReviewStatus;
import com.dailymarket.review.dto.ReviewDtos.AdminReviewView;
import com.dailymarket.review.dto.ReviewDtos.AdminReviewsMeta;
import com.dailymarket.review.dto.ReviewDtos.AdminReviewsPage;
import com.dailymarket.review.dto.ReviewDtos.ReviewCounts;
import com.dailymarket.review.dto.ReviewDtos.ReviewView;
import com.dailymarket.review.repository.ReviewCardRepository;
import com.dailymarket.review.repository.ReviewCommentRepository;
import com.dailymarket.review.repository.ReviewReplyRepository;
import com.dailymarket.review.repository.ReviewRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** admin.reviews.list / update / reply / delete / deleteComment. Every change is audited and republishes the summary. */
@Service
public class AdminReviewService {

    private static final Map<String, String> SORTABLE = Map.of("date", "createdAt", "createdAt", "createdAt", "rating", "rating", "helpful", "helpfulCount");

    private final ReviewRepository reviews;
    private final ReviewCardRepository cards;
    private final ReviewReplyRepository replies;
    private final ReviewCommentRepository comments;
    private final ReviewService reviewService;
    private final ReviewAssembler assembler;
    private final ProductResolver products;
    private final AdminAudit audit;

    public AdminReviewService(ReviewRepository reviews, ReviewCardRepository cards, ReviewReplyRepository replies,
                              ReviewCommentRepository comments, ReviewService reviewService, ReviewAssembler assembler,
                              ProductResolver products, AdminAudit audit) {
        this.reviews = reviews;
        this.cards = cards;
        this.replies = replies;
        this.comments = comments;
        this.reviewService = reviewService;
        this.assembler = assembler;
        this.products = products;
        this.audit = audit;
    }

    /**
     * The Admin › Reviews filters (mock REVIEW_FILTERS): show = unreplied (published, at most 3 stars, no store reply),
     * low (1-2 stars), photos, hidden, pending (no such status in this schema: always empty); anything else = all.
     * rating = exact stars (1..5), productDbId = one product (null = all, -1 = an unknown product), q = text search.
     */
    static Specification<ReviewCard> filter(String show, String q, Integer rating, Long productDbId) {
        return (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            switch (show == null ? "" : show.trim()) {
                case "unreplied" -> {
                    p.add(cb.equal(root.get("status"), ReviewStatus.PUBLISHED));
                    p.add(cb.le(root.get("rating"), (short) 3));
                    p.add(cb.isNull(root.get("replyBody")));
                }
                case "low" -> p.add(cb.le(root.get("rating"), (short) 2));
                case "hidden" -> p.add(cb.equal(root.get("status"), ReviewStatus.HIDDEN));
                case "pending" -> p.add(cb.disjunction());
                case "photos" -> {
                    Subquery<Long> sq = query.subquery(Long.class);
                    var photo = sq.from(ReviewPhoto.class);
                    sq.select(photo.get("id")).where(cb.equal(photo.get("reviewId"), root.get("id")));
                    p.add(cb.exists(sq));
                }
                default -> { /* all */ }
            }
            if (rating != null && rating >= 1 && rating <= 5) p.add(cb.equal(root.get("rating"), rating.shortValue()));
            if (productDbId != null) p.add(cb.equal(root.get("productId"), productDbId));
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                p.add(cb.or(cb.like(cb.lower(root.get("body")), like, '\\'), cb.like(cb.lower(cb.coalesce(root.get("title"), "")), like, '\\'),
                        cb.like(cb.lower(root.get("authorName")), like, '\\')));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
    }

    /** GET /admin/reviews: the filtered page plus meta.counts for the chips and stat cards. */
    @Transactional(readOnly = true)
    public AdminReviewsPage list(String show, String q, Integer rating, String productSlug, PageQuery page) {
        Long productDbId = null;
        if (productSlug != null && !productSlug.isBlank()) {
            try {
                productDbId = products.bySlug(productSlug.trim()).productId();
            } catch (ApiException e) {
                if (e.code() != ErrorCode.NOT_FOUND) throw e;
                productDbId = -1L;                                   // unknown product: nothing matches (as the mock)
            }
        }
        Page<ReviewCard> result = cards.findAll(filter(show, q, rating, productDbId),
                page.toPageable(SORTABLE, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return new AdminReviewsPage(views(result.getContent()),
                new AdminReviewsMeta(result.getNumber() + 1, result.getSize(), result.getTotalElements(), counts()));
    }

    ReviewCounts counts() {
        ReviewCardRepository.AdminCounts c = cards.adminCounts();
        return new ReviewCounts(n(c.getTotal()), n(c.getPublished()), c.getAverage() == null ? BigDecimal.ZERO : c.getAverage(),
                n(c.getUnreplied()), n(c.getLow()), n(c.getPhotos()), n(c.getHidden()));
    }

    private static long n(Long v) {
        return v == null ? 0 : v;
    }

    private List<AdminReviewView> views(List<ReviewCard> list) {
        Map<Long, CatalogClient.ProductRef> refs = products.byIds(list.stream().map(ReviewCard::getProductId).distinct().toList());
        List<ReviewView> items = assembler.views(list, id -> refs.containsKey(id) && refs.get(id).slug() != null ? refs.get(id).slug() : String.valueOf(id), null, null);
        List<AdminReviewView> out = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            ReviewCard c = list.get(i);
            CatalogClient.ProductRef ref = refs.get(c.getProductId());
            out.add(new AdminReviewView(items.get(i), ref == null || ref.name() == null ? items.get(i).productId() : ref.name(),
                    ref == null ? null : ref.image(), Boolean.TRUE.equals(c.getNeedsReply()) && c.getStatus() == ReviewStatus.PUBLISHED));
        }
        return out;
    }

    private AdminReviewView view(Long reviewId) {
        return views(List.of(cards.findById(reviewId).orElseThrow())).getFirst();
    }

    @Transactional
    public AdminReviewView updateStatus(String id, String status) {
        Review r = reviewService.find(id);
        ReviewStatus to = "hidden".equals(status) ? ReviewStatus.HIDDEN : ReviewStatus.PUBLISHED;
        if (r.getStatus() != to) {
            r.setStatus(to);
            reviews.saveAndFlush(r);
            reviewService.changedByStaff(r, to == ReviewStatus.HIDDEN ? "hidden" : "updated");
            audit.record("review." + (to == ReviewStatus.HIDDEN ? "hide" : "publish"), "review", r.getPublicId(),
                    (to == ReviewStatus.HIDDEN ? "Hid" : "Published") + " a review by " + r.getAuthorName(), Map.of("productId", r.getProductId()));
        }
        return view(r.getId());
    }

    /** Empty text removes the reply. staff_member_id is the caller's user id (staff ids aren't in the token). */
    @Transactional
    public AdminReviewView reply(String id, String text, CurrentUser user) {
        Review r = reviewService.find(id);
        if (text == null || text.isBlank()) {
            replies.findById(r.getId()).ifPresent(replies::delete);
            audit.record("review.reply.delete", "review", r.getPublicId(), "Removed the reply to " + r.getAuthorName());
        } else {
            ReviewReply reply = replies.findById(r.getId()).orElseGet(ReviewReply::new);
            reply.setReviewId(r.getId());
            reply.setBody(text.trim());
            reply.setStaffMemberId(user.userId());
            replies.save(reply);
            audit.record("review.reply", "review", r.getPublicId(), "Replied to " + r.getAuthorName(), Map.of("text", text.trim()));
        }
        replies.flush();
        reviewService.changedByStaff(r, "replied");
        return view(r.getId());
    }

    @Transactional
    public void delete(String id) {
        Review r = reviewService.find(id);
        reviews.delete(r);
        reviews.flush();
        reviewService.changedByStaff(r, "deleted");
        audit.record("review.delete", "review", r.getPublicId(), "Deleted a review by " + r.getAuthorName(),
                Map.of("productId", r.getProductId(), "rating", r.getRating()));
    }

    /** Comments are hidden (kept for the record), which removes them from every list. */
    @Transactional
    public void deleteComment(String id, String commentId) {
        Review r = reviewService.find(id);
        UUID cid;
        try {
            cid = UUID.fromString(commentId.startsWith("cmt_") ? commentId.substring(4) : commentId);
        } catch (IllegalArgumentException e) {
            throw ApiException.notFound("Comment", commentId);
        }
        ReviewComment c = comments.findByPublicId(cid)
                .filter(x -> x.getReviewId().equals(r.getId()) && x.getStatus() != ReviewStatus.HIDDEN)   // removed already: 404
                .orElseThrow(() -> ApiException.notFound("Comment", commentId));
        c.setStatus(ReviewStatus.HIDDEN);
        audit.record("review.comment.delete", "review", r.getPublicId(), "Removed a comment by " + c.getAuthorName(), Map.of("commentId", commentId));
    }
}