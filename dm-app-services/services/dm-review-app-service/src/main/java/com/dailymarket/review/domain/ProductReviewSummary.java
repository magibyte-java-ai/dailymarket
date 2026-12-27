package com.dailymarket.review.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** View product_review_summaries (published reviews only). */
@Entity
@Immutable
@Table(name = "product_review_summaries")
@Getter
@NoArgsConstructor
public class ProductReviewSummary {

    @Id
    @Column(name = "product_id")
    private Long productId;

    @Column(name = "review_count")
    private Long reviewCount;

    @Column(name = "average_rating")
    private BigDecimal averageRating;

    @Column(name = "five_star_count")
    private Long fiveStarCount;

    @Column(name = "four_star_count")
    private Long fourStarCount;

    @Column(name = "three_star_count")
    private Long threeStarCount;

    @Column(name = "two_star_count")
    private Long twoStarCount;

    @Column(name = "one_star_count")
    private Long oneStarCount;

    @Column(name = "with_photos_count")
    private Long withPhotosCount;

    public ProductReviewSummary(Long productId, long count, BigDecimal avg, long five, long four, long three, long two, long one, long photos) {
        this.productId = productId;
        this.reviewCount = count;
        this.averageRating = avg;
        this.fiveStarCount = five;
        this.fourStarCount = four;
        this.threeStarCount = three;
        this.twoStarCount = two;
        this.oneStarCount = one;
        this.withPhotosCount = photos;
    }
}