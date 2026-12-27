package com.dailymarket.delivery.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** The fee of a method in a zone; no row = the method isn't offered there. */
@Entity
@Table(name = "zone_method_fees")
@IdClass(ZoneMethodFee.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class ZoneMethodFee extends AuditedEntity {

    @Id
    @Column(name = "zone_id")
    private Long zoneId;

    @Id
    @Column(name = "delivery_method_id")
    private Long deliveryMethodId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal fee;

    public ZoneMethodFee(Long zoneId, Long deliveryMethodId, BigDecimal fee) {
        this.zoneId = zoneId;
        this.deliveryMethodId = deliveryMethodId;
        this.fee = fee;
    }

    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private Long zoneId;
        private Long deliveryMethodId;
    }
}