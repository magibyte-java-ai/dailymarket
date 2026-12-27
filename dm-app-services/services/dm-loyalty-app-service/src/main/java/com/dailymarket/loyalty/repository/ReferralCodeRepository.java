package com.dailymarket.loyalty.repository;

import com.dailymarket.loyalty.domain.ReferralCode;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReferralCodeRepository extends JpaRepository<ReferralCode, Long> {

    Optional<ReferralCode> findByCustomerId(Long customerId);

    /** citext column: the comparison is case-insensitive in the database. */
    @Query(value = "SELECT * FROM referral_codes WHERE code = CAST(:code AS citext)", nativeQuery = true)
    Optional<ReferralCode> findByCode(@Param("code") String code);
}
