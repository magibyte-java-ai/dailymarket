package com.dailymarket.inventory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

/** View stock_availability: available quantity, low flag and customers waiting per stock level. */
@Entity
@Immutable
@Table(name = "stock_availability")
@Getter
public class StockAvailability {

    @Id
    @Column(name = "stock_level_id")
    private Long stockLevelId;

    @Column(name = "store_code", columnDefinition = "citext")
    private String storeCode;

    @Column(name = "product_id")
    private Long productId;

    @Column(name = "variant_id")
    private Long variantId;

    @Column(name = "unit")
    private StockUnit unit;

    @Column(name = "on_hand_quantity")
    private Integer onHandQuantity;

    @Column(name = "reserved_quantity")
    private Integer reservedQuantity;

    @Column(name = "available_quantity")
    private Integer availableQuantity;

    @Column(name = "is_low")
    private Boolean low;

    @Column(name = "customers_waiting")
    private Long customersWaiting;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;
}
