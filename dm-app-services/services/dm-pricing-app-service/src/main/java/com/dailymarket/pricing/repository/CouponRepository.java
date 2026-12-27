package com.dailymarket.pricing.repository;

import com.dailymarket.pricing.domain.Coupon;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface CouponRepository extends JpaRepository<Coupon, Long>, JpaSpecificationExecutor<Coupon> {

    /** {@code code} is citext: compare as citext (a varchar parameter would make Postgres compare as text). */
    @Query(value = "SELECT * FROM coupons WHERE code = CAST(:code AS citext)", nativeQuery = true)
    Optional<Coupon> findByCode(String code);

    @Query("select c from Coupon c where c.active = true and c.expiresOn >= :since order by c.expiresOn, c.code")
    List<Coupon> findVisible(LocalDate since);
}
