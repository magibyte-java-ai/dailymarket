package com.dailymarket.inventory.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** inventory_settings: single row (id = 1). */
@Entity
@Table(name = "inventory_settings")
@Getter
@Setter
public class InventorySettings extends AuditedEntity {

    public static final short ID = 1;

    @Id
    @Column(name = "id")
    private Short id = ID;

    @Column(name = "low_stock_threshold", nullable = false)
    private Integer lowStockThreshold = 10;

    @Column(name = "reservation_minutes", nullable = false)
    private Integer reservationMinutes = 15;
}
