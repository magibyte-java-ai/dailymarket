package com.dailymarket.loyalty.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

/** View points_balances. */
@Entity
@Immutable
@Table(name = "points_balances")
@Getter
public class PointsBalance {

    @Id
    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "tier")
    private String tier;

    @Column(name = "available_points")
    private Long availablePoints;

    @Column(name = "pending_points")
    private Long pendingPoints;

    @Column(name = "available_value", precision = 12, scale = 2)
    private BigDecimal availableValue;
}
