package com.dailymarket.payment.repository;

import com.dailymarket.payment.domain.PaymentTransaction;
import com.dailymarket.payment.domain.ReferenceType;
import com.dailymarket.payment.domain.TransactionType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, Long> {

    List<PaymentTransaction> findByPaymentIntentIdOrderByIdAsc(Long paymentIntentId);

    boolean existsByPaymentIntentIdAndTransactionTypeAndReferenceTypeAndReferenceId(
            Long paymentIntentId, TransactionType type, ReferenceType referenceType, String referenceId);
}
