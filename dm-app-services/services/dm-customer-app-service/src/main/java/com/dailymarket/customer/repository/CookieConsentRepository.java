package com.dailymarket.customer.repository;

import com.dailymarket.customer.domain.CookieConsent;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CookieConsentRepository extends JpaRepository<CookieConsent, Long> {

    Optional<CookieConsent> findByCustomerId(Long customerId);

    Optional<CookieConsent> findByDeviceId(UUID deviceId);

    @Modifying
    @Query("delete from CookieConsent c where c.customerId = :customerId")
    int deleteByCustomer(@Param("customerId") Long customerId);
}
