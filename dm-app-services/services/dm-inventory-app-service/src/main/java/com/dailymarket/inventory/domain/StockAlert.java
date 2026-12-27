package com.dailymarket.inventory.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.LinkedHashSet;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;

/** stock_alerts (+ stock_alert_channels): "Notify me when back in stock". */
@Entity
@Table(name = "stock_alerts")
@Getter
@Setter
public class StockAlert extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "notified_at")
    private OffsetDateTime notifiedAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "stock_alert_channels", joinColumns = @JoinColumn(name = "stock_alert_id"))
    @Column(name = "channel", nullable = false)
    private Set<String> channels = new LinkedHashSet<>();
}
