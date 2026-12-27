package com.dailymarket.inventory.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * stock_levels. The counters (on_hand / reserved) are changed only with atomic SQL in
 * {@link com.dailymarket.inventory.repository.StockCommands}; the entity is used to read and to create rows.
 */
@Entity
@Table(name = "stock_levels")
@Getter
@Setter
public class StockLevel extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "variant_id")
    private Long variantId;

    @Column(name = "unit", nullable = false)
    private StockUnit unit;

    @Column(name = "on_hand_quantity", nullable = false)
    private Integer onHandQuantity = 0;

    @Column(name = "reserved_quantity", nullable = false)
    private Integer reservedQuantity = 0;

    @Column(name = "low_stock_threshold")
    private Integer lowStockThreshold;

    @Column(name = "bucket_count", nullable = false)
    private Short bucketCount = 1;

    public int available() {
        return onHandQuantity - reservedQuantity;
    }
}
