package com.dailymarket.delivery.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.math.BigDecimal;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** View zone_delivery_options: every method a zone offers, with its fee (one row per postcode range). */
@Entity
@Immutable
@Table(name = "zone_delivery_options")
@IdClass(ZoneDeliveryOption.Key.class)
@Getter
@NoArgsConstructor
public class ZoneDeliveryOption {

    @Id
    @Column(name = "zone_id")
    private Long zoneId;

    @Id
    @Column(name = "method_code", columnDefinition = "citext")
    private String methodCode;

    /** int4range as text, e.g. "[50000,51000)". */
    @Id
    @Column(name = "postcode_range", columnDefinition = "int4range")
    private String postcodeRange;

    @Column(name = "zone_code", columnDefinition = "citext")
    private String zoneCode;

    @Column(name = "zone_name")
    private String zoneName;

    @Column(name = "method_group")
    private String methodGroup;

    @Column(name = "method_name")
    private String methodName;

    @Column(precision = 12, scale = 2)
    private BigDecimal fee;

    @Column(name = "free_delivery_threshold", precision = 12, scale = 2)
    private BigDecimal freeDeliveryThreshold;

    @Column(name = "lead_days")
    private Short leadDays;

    @NoArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private Long zoneId;
        private String methodCode;
        private String postcodeRange;
    }
}