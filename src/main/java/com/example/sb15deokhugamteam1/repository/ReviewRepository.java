
package com.example.sb15deokhugamteam1.repository;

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

public interface ReviewRepository extends JpaRepository<Review, UUID> {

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

    // 사용자 물리 삭제 전 리뷰 관련 통계 정리
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            WITH review_stats AS (
                SELECT
                    book_id,
                    COUNT(*)::integer AS review_count,
                    SUM(rating)::bigint AS rating_sum
                FROM reviews
                WHERE user_id = :userId
                  AND deleted_at IS NULL
                GROUP BY book_id
            ),
            updated_books AS (
                UPDATE books b
                SET
                    review_count = GREATEST(
                        b.review_count - rs.review_count, 0
                    ),
                    rating_sum = GREATEST(
                        b.rating_sum - rs.rating_sum, 0
                    ),
                    rating = CASE
                        WHEN GREATEST(
                            b.review_count - rs.review_count, 0
                        ) = 0
                            THEN 0.0
                        ELSE
                            GREATEST(
                                b.rating_sum - rs.rating_sum, 0
                            )::double precision
                            / GREATEST(
                                b.review_count - rs.review_count, 0
                            )
                    END
                FROM review_stats rs
                WHERE b.id = rs.book_id
                RETURNING b.id
            ),
            like_stats AS (
                SELECT
                    rl.review_id,
                    COUNT(*)::bigint AS like_count
                FROM review_likes rl
                JOIN reviews r ON r.id = rl.review_id
                WHERE rl.user_id = :userId
                  AND r.user_id <> :userId
                GROUP BY rl.review_id
            )
            UPDATE reviews r
            SET like_count = GREATEST(
                r.like_count::bigint - ls.like_count, 0
            )::integer
            FROM like_stats ls
            WHERE r.id = ls.review_id
            """, nativeQuery = true)
    int cleanupUserData(@Param("userId") UUID userId);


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
    void decreaseCommentCountBy(
            @Param("reviewId") UUID reviewId,
            @Param("count") int count
    );
}
