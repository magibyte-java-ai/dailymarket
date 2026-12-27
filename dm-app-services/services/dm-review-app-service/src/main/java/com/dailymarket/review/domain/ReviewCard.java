package com.dailymarket.review.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** View review_cards: a review with helpful/comment counts, photos and the store reply. */
@Entity
@Immutable
@Table(name = "review_cards")
@Getter
@Setter
@NoArgsConstructor
public class ReviewCard {

    @Id
    private Long id;

    @Column(name = "public_id")
    private UUID publicId;

    @Column(name = "product_id")
    private Long productId;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "author_name")
    private String authorName;

    private Short rating;

    private String title;

    private String body;

    private ReviewStatus status;

    @Column(name = "is_verified_buyer")
    private Boolean verifiedBuyer;

    @Column(name = "helpful_count")
    private Long helpfulCount;

    @Column(name = "comment_count")
    private Long commentCount;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "photo_urls")
    private String[] photoUrls;

    @Column(name = "reply_body")
    private String replyBody;

    @Column(name = "reply_author")
    private String replyAuthor;

    @Column(name = "replied_at")
    private OffsetDateTime repliedAt;

    @Column(name = "needs_reply")
    private Boolean needsReply;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;
}