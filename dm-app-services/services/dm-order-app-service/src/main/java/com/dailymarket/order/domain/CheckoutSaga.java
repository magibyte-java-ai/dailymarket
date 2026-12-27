package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * checkout_sagas: state of the event-orchestrated checkout. Created with the order (awaiting_payment, running);
 * PAYMENT_AUTHORIZED completes it; a payment / stock failure or a cancellation moves it to compensating, failed.
 */
@Entity
@Table(name = "checkout_sagas")
@Getter
@Setter
@NoArgsConstructor
public class CheckoutSaga extends AuditedEntity {

    public static final String STEP_AWAITING_PAYMENT = "awaiting_payment";
    public static final String STEP_COMPLETED = "completed";
    public static final String STEP_COMPENSATING = "compensating";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false, unique = true)
    private Long orderId;

    @Column(name = "current_step", nullable = false)
    private String currentStep;

    @Column(name = "state", nullable = false)
    private String state = "running";       // running | completed | failed

    @Column(name = "deadline_at", nullable = false)
    private OffsetDateTime deadlineAt;

    @Column(name = "last_error")
    private String lastError;

    public void complete() {
        if (!"running".equals(state)) return;
        currentStep = STEP_COMPLETED;
        state = "completed";
    }

    public void fail(String error) {
        if (!"running".equals(state)) return;
        currentStep = STEP_COMPENSATING;
        state = "failed";
        lastError = error;
    }
}
