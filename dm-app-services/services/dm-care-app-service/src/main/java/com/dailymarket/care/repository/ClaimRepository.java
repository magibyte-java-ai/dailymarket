package com.dailymarket.care.repository;

import com.dailymarket.care.domain.Claim;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ClaimRepository extends JpaRepository<Claim, Long> {

    @Query(value = "SELECT * FROM claims WHERE claim_number = CAST(:n AS citext)", nativeQuery = true)
    Optional<Claim> findByClaimNumber(String n);

    @Query(value = "SELECT EXISTS (SELECT 1 FROM claims WHERE claim_number = CAST(:n AS citext))", nativeQuery = true)
    boolean claimNumberTaken(String n);
}