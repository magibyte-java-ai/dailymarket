package com.dailymarket.review.repository;

import com.dailymarket.review.domain.Review;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ReviewRepository extends JpaRepository<Review, Long> {

    Optional<Review> findByPublicId(UUID publicId);

    Optional<Review> findByProductIdAndCustomerId(Long productId, Long customerId);

    /** ORDER_DELIVERED: reviews already written for these products become "verified buyer". */
    @Modifying
    @Query("update Review r set r.orderId = :orderId where r.customerId = :customerId and r.productId in :productIds and r.orderId is null")
    int markVerified(Long customerId, List<Long> productIds, Long orderId);

    /** CUSTOMER_DELETED (PDPA): the author becomes anonymous; the row and rating stay. */
    @Modifying
    @Query("update Review r set r.authorName = :name where r.customerId = :customerId")
    int anonymise(Long customerId, String name);

    List<Review> findByCustomerId(Long customerId);
}