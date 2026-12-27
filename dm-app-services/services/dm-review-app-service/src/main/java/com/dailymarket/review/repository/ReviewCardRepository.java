package com.dailymarket.review.repository;

import com.dailymarket.review.domain.ReviewCard;
import com.dailymarket.review.domain.ReviewStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface ReviewCardRepository extends JpaRepository<ReviewCard, Long>, JpaSpecificationExecutor<ReviewCard> {

    @Query("""
            select c from ReviewCard c
             where c.productId = :productId and c.status = :status
               and (:stars is null or c.rating = :stars)
               and (:photos = false or exists (select p.id from ReviewPhoto p where p.reviewId = c.id))
            """)
    Page<ReviewCard> productPage(Long productId, ReviewStatus status, Short stars, boolean photos, Pageable pageable);

    Optional<ReviewCard> findByProductIdAndCustomerId(Long productId, Long customerId);

    List<ReviewCard> findByProductIdAndStatus(Long productId, ReviewStatus status, Pageable pageable);

    /** Admin › Reviews chips and stat cards, over the whole table (same rules as AdminReviewService.filter). */
    @Query(nativeQuery = true, value = """
            SELECT count(*)                                                                         AS total,
                   count(*) FILTER (WHERE status = 'published')                                     AS published,
                   coalesce(round(avg(rating) FILTER (WHERE status = 'published'), 2), 0)           AS average,
                   count(*) FILTER (WHERE status = 'published' AND rating <= 3 AND reply_body IS NULL) AS unreplied,
                   count(*) FILTER (WHERE rating <= 2)                                              AS low,
                   count(*) FILTER (WHERE cardinality(photo_urls) > 0)                              AS photos,
                   count(*) FILTER (WHERE status = 'hidden')                                        AS hidden
              FROM review_cards
            """)
    AdminCounts adminCounts();

    interface AdminCounts {
        Long getTotal();
        Long getPublished();
        java.math.BigDecimal getAverage();
        Long getUnreplied();
        Long getLow();
        Long getPhotos();
        Long getHidden();
    }
}