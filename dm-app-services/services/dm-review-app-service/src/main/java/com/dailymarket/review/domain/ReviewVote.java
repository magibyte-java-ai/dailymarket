package com.dailymarket.review.domain;

import com.dailymarket.platform.persistence.jpa.CreatedAtEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** One helpful vote per shopper: voter_key 'c:&lt;customer id&gt;' or 'g:&lt;guest cart id&gt;'. */
@Entity
@Table(name = "review_votes")
@IdClass(ReviewVote.Key.class)
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class ReviewVote extends CreatedAtEntity {

    @Id
    @Column(name = "review_id")
    private Long reviewId;

    @Id
    @Column(name = "voter_key")
    private String voterKey;

    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private Long reviewId;
        private String voterKey;
    }
}