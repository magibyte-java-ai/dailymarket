package com.dailymarket.care.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "claim_photos")
@Getter
@NoArgsConstructor
public class ClaimPhoto extends AuditedEntity {

    public static final int MAX = 6;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "claim_id", nullable = false)
    private Long claimId;

    @Column(nullable = false)
    private Short position;

    @Column(name = "image_url", nullable = false)
    private String imageUrl;

    public ClaimPhoto(Long claimId, int position, String imageUrl) {
        this.claimId = claimId;
        this.position = (short) position;
        this.imageUrl = imageUrl;
    }
}