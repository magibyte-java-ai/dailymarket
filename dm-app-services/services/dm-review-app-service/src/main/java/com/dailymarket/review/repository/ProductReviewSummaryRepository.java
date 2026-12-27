package com.dailymarket.review.repository;

import com.dailymarket.review.domain.ProductReviewSummary;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductReviewSummaryRepository extends JpaRepository<ProductReviewSummary, Long> {

    List<ProductReviewSummary> findByProductIdIn(Collection<Long> productIds);
}