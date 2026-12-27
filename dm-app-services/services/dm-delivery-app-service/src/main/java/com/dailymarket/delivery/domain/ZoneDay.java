package com.dailymarket.delivery.domain;

import com.dailymarket.platform.persistence.jpa.CreatedAtEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A weekday (0 = Sunday) a zone is served. */
@Entity
@Table(name = "delivery_zone_days")
@IdClass(ZoneDay.Key.class)
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class ZoneDay extends CreatedAtEntity {

    @Id
    @Column(name = "zone_id")
    private Long zoneId;

    @Id
    @Column(name = "weekday")
    private Short weekday;

    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private Long zoneId;
        private Short weekday;
    }
}