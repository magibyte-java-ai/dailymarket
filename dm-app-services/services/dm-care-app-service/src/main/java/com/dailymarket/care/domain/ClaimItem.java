package com.dailymarket.care.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** items: [{ index, qty, reason }]; line_number = the order item's index. */
@Entity
@Table(name = "claim_items")
@Getter
@Setter
@NoArgsConstructor
public class ClaimItem extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "claim_id", nullable = false)
    private Long claimId;

    @Column(name = "order_item_id", nullable = false)
    private Long orderItemId;

    @Column(name = "line_number", nullable = false)
    private Short lineNumber;

    @Column(name = "item_name", nullable = false)
    private String itemName;

    @Column(nullable = false)
    private Integer quantity;

    @Column(nullable = false)
    private String reason;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;
}