package com.dailymarket.review.repository;

import com.dailymarket.review.domain.ReviewPhoto;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ReviewPhotoRepository extends JpaRepository<ReviewPhoto, Long> {

    List<ReviewPhoto> findByReviewIdOrderByPositionAsc(Long reviewId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ReviewPhoto p where p.reviewId = :reviewId")
    void deleteByReviewId(Long reviewId);
}