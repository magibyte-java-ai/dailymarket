package com.dailymarket.payment.domain;

import com.dailymarket.platform.persistence.jpa.CreatedAtEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Raw gateway traffic (append-only, partitioned by month: PK is (id, created_at); id is mapped as the @Id). */
@Entity
@Table(name = "gateway_messages")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GatewayMessage extends CreatedAtEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_intent_id", nullable = false, updatable = false)
    private Long paymentIntentId;

    @Column(name = "direction", nullable = false, updatable = false)
    private GatewayDirection direction;

    @Column(name = "message_type", nullable = false, updatable = false)
    private GatewayMessageType messageType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "body", nullable = false, updatable = false)
    private Map<String, Object> body;

    @Column(name = "is_signature_valid", updatable = false)
    private Boolean signatureValid;

    public GatewayMessage(Long paymentIntentId, GatewayDirection direction, GatewayMessageType type,
                          Map<String, Object> body, Boolean signatureValid) {
        this.paymentIntentId = paymentIntentId;
        this.direction = direction;
        this.messageType = type;
        this.body = body;
        this.signatureValid = signatureValid;
    }
}
