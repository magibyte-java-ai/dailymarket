package com.dailymarket.review.service;

import com.dailymarket.review.domain.ReviewCard;
import com.dailymarket.review.domain.ReviewComment;
import com.dailymarket.review.domain.ReviewStatus;
import com.dailymarket.review.dto.ReviewDtos.CommentView;
import com.dailymarket.review.dto.ReviewDtos.Reply;
import com.dailymarket.review.dto.ReviewDtos.ReviewView;
import com.dailymarket.review.mapper.ReviewMapper;
import com.dailymarket.review.repository.ReviewCommentRepository;
import com.dailymarket.review.repository.ReviewVoteRepository;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** review_cards rows → Review items, loading comments and the caller's votes in one query each. */
@Component
public class ReviewAssembler {

    private final ReviewCommentRepository comments;
    private final ReviewVoteRepository votes;
    private final ReviewMapper mapper;

    public ReviewAssembler(ReviewCommentRepository comments, ReviewVoteRepository votes, ReviewMapper mapper) {
        this.comments = comments;
        this.votes = votes;
        this.mapper = mapper;
    }

    /**
     * @param slugs    product id → slug (missing → the numeric id)
     * @param viewerId the customer viewing (for "mine"), or null
     * @param voterKey c:&lt;id&gt; / g:&lt;cart&gt; of the viewer (for "votedHelpful"), or null
     */
    public List<ReviewView> views(List<ReviewCard> cards, Function<Long, String> slugs, Long viewerId, String voterKey) {
        if (cards.isEmpty()) return List.of();
        List<Long> ids = cards.stream().map(ReviewCard::getId).toList();
        Map<Long, List<CommentView>> byReview = comments.findByReviewIdInAndStatusOrderByCreatedAtAsc(ids, ReviewStatus.PUBLISHED).stream()
                .collect(Collectors.groupingBy(ReviewComment::getReviewId, Collectors.mapping(mapper::toView, Collectors.toList())));
        Set<Long> voted = voterKey == null ? Set.of() : new HashSet<>(votes.votedReviewIds(voterKey, ids));
        return cards.stream().map(c -> view(c, slugs.apply(c.getProductId()), byReview.getOrDefault(c.getId(), List.of()),
                viewerId != null && Objects.equals(viewerId, c.getCustomerId()), voted.contains(c.getId()))).toList();
    }

    static ReviewView view(ReviewCard c, String productSlug, List<CommentView> comments, boolean mine, boolean voted) {
        return ReviewView.builder()
                .id(c.getPublicId().toString())
                .productId(productSlug)
                .author(c.getAuthorName())
                .rating(c.getRating())
                .title(c.getTitle())
                .text(c.getBody())
                .photos(c.getPhotoUrls() == null ? List.of() : Arrays.asList(c.getPhotoUrls()))
                .date(c.getCreatedAt())
                .verified(Boolean.TRUE.equals(c.getVerifiedBuyer()))
                .helpful(c.getHelpfulCount() == null ? 0 : c.getHelpfulCount())
                .status(c.getStatus().dbValue())
                .reply(c.getReplyBody() == null ? null : new Reply(c.getReplyBody(), c.getRepliedAt(), c.getReplyAuthor()))
                .comments(comments)
                .mine(mine)
                .votedHelpful(voted)
                .build();
    }
}