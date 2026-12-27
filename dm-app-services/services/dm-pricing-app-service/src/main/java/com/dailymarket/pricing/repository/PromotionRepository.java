package com.dailymarket.pricing.repository;

import com.dailymarket.pricing.domain.Promotion;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface PromotionRepository extends JpaRepository<Promotion, Long>, JpaSpecificationExecutor<Promotion> {

    Optional<Promotion> findBySlug(String slug);

    boolean existsBySlug(String slug);
}
