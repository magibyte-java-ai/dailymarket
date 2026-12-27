package com.dailymarket.loyalty.repository;

import com.dailymarket.loyalty.domain.Referral;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReferralRepository extends JpaRepository<Referral, Long> {

    Optional<Referral> findByRefereeCustomerId(Long refereeCustomerId);

    List<Referral> findByReferralCodeIdOrderByCreatedAtDesc(Long referralCodeId);
}
