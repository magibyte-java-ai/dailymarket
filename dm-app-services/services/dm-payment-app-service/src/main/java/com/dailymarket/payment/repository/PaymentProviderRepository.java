package com.dailymarket.payment.repository;

import com.dailymarket.payment.domain.PaymentProvider;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PaymentProviderRepository extends JpaRepository<PaymentProvider, Long> {

    List<PaymentProvider> findByActiveTrueOrderByPaymentMethodAscSortOrderAsc();

    /** By code ("maybank2u") or display name ("Maybank2u"), case-insensitive. */
    @Query("select p from PaymentProvider p where p.active = true and (lower(p.code) = lower(:key) or lower(p.name) = lower(:key))")
    Optional<PaymentProvider> findActiveByCodeOrName(String key);
}
