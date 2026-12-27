package com.dailymarket.order.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** View order_summaries: My Orders and the admin list (OrderSummary), with the derived customer status. */
@Entity
@Immutable
@Table(name = "order_summaries")
@Getter
@NoArgsConstructor
public class OrderSummaryView {

    @Id
    private Long id;

    @Column(name = "order_number", columnDefinition = "citext")
    private String orderNumber;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "status")
    private OrderStatus status;

    @Column(name = "payment_status")
    private PaymentStatus paymentStatus;

    @Column(name = "customer_status")
    private String customerStatus;          // processing | unpaid | shipping | delivered | canceled

    @Column(name = "item_count")
    private Long itemCount;

    @Column(name = "total_amount", precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "amount_due")
    private BigDecimal amountDue;

    @Column(name = "delivery_method")
    private String deliveryMethod;

    @Column(name = "delivery_date")
    private LocalDate deliveryDate;

    @Column(name = "slot_label")
    private String slotLabel;

    @Column(name = "can_cancel")
    private Boolean canCancel;

    @Column(name = "delivered_at")
    private OffsetDateTime deliveredAt;
}
