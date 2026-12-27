package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** orders. {@code orderNumber} ("DM-888801") is the id the API exposes. */
@Entity
@Table(name = "orders")
@Getter
@Setter
@NoArgsConstructor
public class Order extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_number", nullable = false, unique = true, columnDefinition = "citext")
    private String orderNumber;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "contact_name", nullable = false)
    private String contactName;

    @Column(name = "contact_email", nullable = false, columnDefinition = "citext")
    private String contactEmail;

    @Column(name = "contact_phone", nullable = false)
    private String contactPhone;

    @Column(name = "language_code", nullable = false)
    private String languageCode = "en";

    @Column(name = "status", nullable = false)
    private OrderStatus status;

    @Column(name = "status_changed_at", nullable = false)
    private OffsetDateTime statusChangedAt;

    @Column(name = "payment_method", nullable = false)
    private PaymentMethod paymentMethod;

    @Column(name = "payment_provider")
    private String paymentProvider;

    @Column(name = "payment_status", nullable = false)
    private PaymentStatus paymentStatus = PaymentStatus.UNPAID;

    @Column(name = "paid_at")
    private OffsetDateTime paidAt;

    @Column(name = "subtotal_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal subtotalAmount;

    @Column(name = "coupon_code", columnDefinition = "citext")
    private String couponCode;

    @Column(name = "coupon_discount", nullable = false, precision = 12, scale = 2)
    private BigDecimal couponDiscount = BigDecimal.ZERO;

    @Column(name = "promotion_discount", nullable = false, precision = 12, scale = 2)
    private BigDecimal promotionDiscount = BigDecimal.ZERO;

    @Column(name = "shipping_fee", nullable = false, precision = 12, scale = 2)
    private BigDecimal shippingFee = BigDecimal.ZERO;

    @Column(name = "shipping_discount", nullable = false, precision = 12, scale = 2)
    private BigDecimal shippingDiscount = BigDecimal.ZERO;

    @Column(name = "sst_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal sstAmount = BigDecimal.ZERO;

    @Column(name = "points_redeemed", nullable = false)
    private int pointsRedeemed;

    @Column(name = "points_discount", nullable = false, precision = 12, scale = 2)
    private BigDecimal pointsDiscount = BigDecimal.ZERO;

    @Column(name = "wallet_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal walletAmount = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "weight_hold_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal weightHoldAmount = BigDecimal.ZERO;

    @Column(name = "is_hold_released", nullable = false)
    private boolean holdReleased;

    @Column(name = "final_amount", precision = 12, scale = 2)
    private BigDecimal finalAmount;

    @Column(name = "points_to_earn", nullable = false)
    private int pointsToEarn;

    @Column(name = "substitution_preference", nullable = false)
    private Substitution substitutionPreference = Substitution.SIMILAR;

    @Column(name = "customer_note")
    private String customerNote;

    @Column(name = "pdpa_consent", nullable = false)
    private boolean pdpaConsent;

    @Column(name = "marketing_consent", nullable = false)
    private boolean marketingConsent;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "quote_id")
    private UUID quoteId;

    @Column(name = "idempotency_key", unique = true)
    private String idempotencyKey;

    /** The cart the order was placed from (V3): "g-…" for guests, "c-{id}" for customers. */
    @Column(name = "cart_id")
    private String cartId;

    /** What the customer finally pays: the weighed amount once packed, otherwise the checkout total. */
    public BigDecimal amountDue() {
        return finalAmount != null ? finalAmount : totalAmount;
    }

    /**
     * orders has no public_id column, so events carry a stable name-based UUID derived from the order number
     * (same value every time, never sequential).
     */
    public UUID publicId() {
        return publicIdOf(orderNumber);
    }

    public static UUID publicIdOf(String orderNumber) {
        return UUID.nameUUIDFromBytes(("dm-order:" + orderNumber.toUpperCase()).getBytes(StandardCharsets.UTF_8));
    }
}
