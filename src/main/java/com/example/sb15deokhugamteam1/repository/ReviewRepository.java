
package com.example.sb15deokhugamteam1.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.example.sb15deokhugamteam1.entity.Review;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface ReviewRepository extends JpaRepository<Review, UUID> {

    List<Review> findAllByUser_Id(UUID userId);

    // 삭제되지 않은 리뷰만 중복 확인
    boolean existsByBook_IdAndUser_IdAndDeletedAtIsNull(
            UUID bookId,
            UUID userId
    );

    // 리뷰 잠금 조회
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Review r WHERE r.id = :id")
    Optional<Review> findByIdForUpdate(@Param("id") UUID id);

    // 삭제되지 않은 리뷰 잠금 조회
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r
            FROM Review r
            WHERE r.id = :id
              AND r.deletedAt IS NULL
            """)
    Optional<Review> findActiveByIdForUpdate(@Param("id") UUID id);

    // 삭제되지 않은 리뷰 단건 조회
    Optional<Review> findByIdAndDeletedAtIsNull(UUID id);

    boolean existsByIdAndDeletedAtIsNull(UUID id);

    // 특정 도서의 삭제되지 않은 리뷰 목록 조회
    Page<Review> findAllByBook_IdAndDeletedAtIsNull(
            UUID bookId,
            Pageable pageable
    );

    // 좋아요 처리를 위한 리뷰 비관적 쓰기 잠금 조회
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r
            FROM Review r
            WHERE r.id = :reviewId
              AND r.deletedAt IS NULL
            """)
    Optional<Review> findByIdAndDeletedAtIsNullForUpdate(
            @Param("reviewId") UUID reviewId
    );

    // 사용자 물리 삭제 시 리뷰 삭제
    @Modifying
    @Query("DELETE FROM Review r WHERE r.user.id = :userId")
    void deleteAllByUserId(@Param("userId") UUID userId);

    // DB에서 리뷰 좋아요 수 직접 증가
    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE Review r
            SET r.likeCount = r.likeCount + 1
            WHERE r.id = :reviewId
              AND r.deletedAt IS NULL
            """)
    int increaseLikeCount(@Param("reviewId") UUID reviewId);

    // DB에서 리뷰 좋아요 수 직접 감소
    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE Review r
            SET r.likeCount = CASE
                WHEN r.likeCount > 0 THEN r.likeCount - 1
                ELSE 0
            END
            WHERE r.id = :reviewId
              AND r.deletedAt IS NULL
            """)
    int decreaseLikeCount(@Param("reviewId") UUID reviewId);

    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE Review r
            SET r.commentCount = r.commentCount + 1
            WHERE r.id = :reviewId
              AND r.deletedAt IS NULL
            """)
    int increaseCommentCount(@Param("reviewId") UUID reviewId);

    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE Review r
            SET r.commentCount = CASE
                WHEN r.commentCount > 0 THEN r.commentCount - 1
                ELSE 0
            END
            WHERE r.id = :reviewId
            """)
    int decreaseCommentCount(@Param("reviewId") UUID reviewId);

    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE Review r
            SET r.commentCount = CASE
                WHEN r.commentCount >= :count THEN r.commentCount - :count
                ELSE 0
            END
            WHERE r.id = :reviewId
            """)
    void decreaseCommentCountBy(@Param("reviewId") UUID reviewId, @Param("count") int count);
}
