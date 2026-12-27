package com.dailymarket.review.repository;

import com.dailymarket.review.domain.ReviewVote;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ReviewVoteRepository extends JpaRepository<ReviewVote, ReviewVote.Key> {

    @Query("select v.reviewId from ReviewVote v where v.voterKey = :voterKey and v.reviewId in :reviewIds")
    List<Long> votedReviewIds(String voterKey, Collection<Long> reviewIds);

    long countByReviewId(Long reviewId);

    /** Plain INSERT so the database rules apply: PK → ALREADY_VOTED, trigger → OWN_REVIEW. */
    @Modifying
    @Query(value = "INSERT INTO review_votes (review_id, voter_key) VALUES (:reviewId, :voterKey)", nativeQuery = true)
    int insert(Long reviewId, String voterKey);
}