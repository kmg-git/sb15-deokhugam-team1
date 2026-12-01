package com.example.sb15deokhugamteam1.repository;

import com.example.sb15deokhugamteam1.entity.Review;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface ReviewCleanupRepository extends Repository<Review, UUID> {

    // 리뷰에 연결된 알림 전체 삭제
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM Notification n WHERE n.review.id = :reviewId")
    void deleteNotificationsByReviewId(@Param("reviewId") UUID reviewId);

    // 리뷰에 연결된 댓글 전체 삭제
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM Comment c WHERE c.review.id = :reviewId")
    void deleteCommentsByReviewId(@Param("reviewId") UUID reviewId);
}