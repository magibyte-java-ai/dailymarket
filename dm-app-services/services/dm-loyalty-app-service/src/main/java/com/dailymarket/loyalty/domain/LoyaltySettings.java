package com.dailymarket.loyalty.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** loyalty_settings: single row (id = 1) with the earn/redeem/referral rules. */
@Entity
@Table(name = "loyalty_settings")
@Getter
@NoArgsConstructor
public class LoyaltySettings extends AuditedEntity {

    public static final short ID = 1;

    @Id
    private Short id;

    @Column(name = "points_earned_per_ringgit", nullable = false)
    private Integer pointsEarnedPerRinggit;

    @Column(name = "points_per_ringgit_redeemed", nullable = false)
    private Integer pointsPerRinggitRedeemed;

    @Column(name = "min_points_to_redeem", nullable = false)
    private Integer minPointsToRedeem;

    @Column(name = "max_redeem_percent", precision = 5, scale = 2, nullable = false)
    private BigDecimal maxRedeemPercent;

    @Column(name = "referral_reward_amount", precision = 12, scale = 2, nullable = false)
    private BigDecimal referralRewardAmount;

    @Column(name = "referral_min_order_amount", precision = 12, scale = 2, nullable = false)
    private BigDecimal referralMinOrderAmount;

    /** For tests and the defaults fallback. */
    public LoyaltySettings(int earnPerRinggit, int pointsPerRinggit, int minPoints, BigDecimal maxPercent,
                           BigDecimal referralReward, BigDecimal referralMinOrder) {
        this.id = ID;
        this.pointsEarnedPerRinggit = earnPerRinggit;
        this.pointsPerRinggitRedeemed = pointsPerRinggit;
        this.minPointsToRedeem = minPoints;
        this.maxRedeemPercent = maxPercent;
        this.referralRewardAmount = referralReward;
        this.referralMinOrderAmount = referralMinOrder;
    }

    /** RM per point (100 points = RM1 → 0.0100). */
    public BigDecimal pointValue() {
        return BigDecimal.ONE.divide(BigDecimal.valueOf(pointsPerRinggitRedeemed), 4, RoundingMode.HALF_UP);
    }

    /** 50.00 % → 0.5 */
    public BigDecimal maxRedeemRatio() {
        return maxRedeemPercent.divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP).stripTrailingZeros();
    }

    public BigDecimal valueOf(long points) {
        return BigDecimal.valueOf(points).divide(BigDecimal.valueOf(pointsPerRinggitRedeemed), 2, RoundingMode.DOWN);
    }
}
