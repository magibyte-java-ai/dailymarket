package com.dailymarket.review.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "review_photos")
@Getter
@Setter
@NoArgsConstructor
public class ReviewPhoto extends AuditedEntity {

    public static final int MAX = 6;   // position 0..5

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "review_id", nullable = false)
    private Long reviewId;

    @Column(nullable = false)
    private Short position;

    @Column(name = "image_url", nullable = false)
    private String imageUrl;

    @Column(name = "width_px")
    private Integer widthPx;

    @Column(name = "height_px")
    private Integer heightPx;

    public ReviewPhoto(Long reviewId, int position, String imageUrl) {
        this.reviewId = reviewId;
        this.position = (short) position;
        this.imageUrl = imageUrl;
    }
}