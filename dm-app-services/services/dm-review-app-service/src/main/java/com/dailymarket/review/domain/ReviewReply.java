package com.dailymarket.review.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** The store's public reply (one per review). */
@Entity
@Table(name = "review_replies")
@Getter
@Setter
@NoArgsConstructor
public class ReviewReply extends AuditedEntity {

    @Id
    @Column(name = "review_id")
    private Long reviewId;

    @Column(nullable = false)
    private String body;

    @Column(name = "author_name", nullable = false)
    private String authorName = "DailyMarket";

    @Column(name = "staff_member_id")
    private Long staffMemberId;
}