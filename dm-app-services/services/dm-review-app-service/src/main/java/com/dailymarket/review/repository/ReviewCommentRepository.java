package com.dailymarket.review.repository;

import com.dailymarket.review.domain.ReviewComment;
import com.dailymarket.review.domain.ReviewStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ReviewCommentRepository extends JpaRepository<ReviewComment, Long> {

    List<ReviewComment> findByReviewIdInAndStatusOrderByCreatedAtAsc(Collection<Long> reviewIds, ReviewStatus status);

    Optional<ReviewComment> findByPublicId(UUID publicId);

    @Modifying
    @Query("update ReviewComment c set c.authorName = :name where c.authorType = 'customer' and c.authorId = :customerId")
    int anonymise(Long customerId, String name);
}