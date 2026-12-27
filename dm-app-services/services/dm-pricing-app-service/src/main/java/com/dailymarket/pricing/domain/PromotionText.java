package com.dailymarket.pricing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A row of promotion_translations (zh / ms). */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class PromotionText {

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "badge")
    private String badge;
}
