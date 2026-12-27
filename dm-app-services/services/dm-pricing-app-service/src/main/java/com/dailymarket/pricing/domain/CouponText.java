package com.dailymarket.pricing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A row of coupon_translations (zh / ms); English lives on the coupon itself. */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CouponText {

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "label", nullable = false)
    private String label;
}
