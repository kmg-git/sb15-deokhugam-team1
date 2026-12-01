
package com.example.sb15deokhugamteam1.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

@Entity
@Table(
        name = "review_likes",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uq_review_likes_review_user",
                        columnNames = {"review_id", "user_id"}
                )
        }
)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReviewLike extends BaseEntity {

    public static ReviewLike create(Review review, User user) {
        ReviewLike reviewLike = new ReviewLike();
        reviewLike.review = review;
        reviewLike.user = user;
        return reviewLike;
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "review_id", nullable = false)
    private Review review;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    public ReviewLike(Review review, User user) {
        if (review == null) {
            throw new IllegalArgumentException("review must not be null");
        }
        if (user == null) {
            throw new IllegalArgumentException("user must not be null");
        }
        this.review = review;
        this.user = user;
    }

}
