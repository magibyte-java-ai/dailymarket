package com.dailymarket.review.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One review per customer per product (uq_reviews_one_per_customer → ALREADY_REVIEWED). order_id set = verified buyer. */
@Entity
@Table(name = "reviews")
@Getter
@Setter
@NoArgsConstructor
public class Review extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId = UUID.randomUUID();

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "author_name", nullable = false)
    private String authorName;

    @Column(nullable = false)
    private Short rating;

    private String title;

    @Column(nullable = false)
    private String body;

    @Column(name = "language_code", nullable = false)
    private String languageCode = "en";

    @Column(nullable = false)
    private ReviewStatus status = ReviewStatus.PUBLISHED;
}