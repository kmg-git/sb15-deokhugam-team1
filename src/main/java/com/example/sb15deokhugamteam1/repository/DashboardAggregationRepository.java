package com.example.sb15deokhugamteam1.repository;

import com.example.sb15deokhugamteam1.entity.Review;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 대시보드 랭킹 산출을 위해 원본 도메인(Book, Review, User, Comment)에서 기간별 집계 원천 데이터를 조회하는 리포지토리.
 */
public interface DashboardAggregationRepository extends JpaRepository<Review, UUID> {

    interface PopularBookRaw {

        UUID getBookId();

        String getTitle();

        String getAuthor();

        String getThumbnailUrl();

        Long getReviewCount();

        Double getAverageRating();

        Instant getBookCreatedAt();
    }

    interface PopularReviewRaw {

        UUID getReviewId();

        UUID getBookId();

        String getBookTitle();

        String getBookThumbnailUrl();

        UUID getUserId();

        String getUserNickname();

        String getReviewContent();

        Double getReviewRating();

        Long getPeriodCommentCount();

        Instant getReviewCreatedAt();
    }

    interface ReviewLikeCountRaw {

        UUID getReviewId();

        Long getLikeCount();
    }

    interface UserReviewActivityRaw {

        UUID getUserId();

        String getNickname();

        Instant getUserCreatedAt();

        UUID getReviewId();

        Long getReviewPeriodCommentCount();
    }

    interface UserLikeCountRaw {

        UUID getUserId();

        String getNickname();

        Instant getUserCreatedAt();

        Long getLikeCount();
    }

    interface UserCommentCountRaw {

        UUID getUserId();

        String getNickname();

        Instant getUserCreatedAt();

        Long getCommentCount();
    }

    /**
     * 1. 인기 도서 집계 원천: 활성 도서 기준 기간 내 리뷰 수와 평균 평점 (논리 삭제된 리뷰도 포함)
     * 삭제 후 다시 쓰기로 순위를 올릴 수 없게 같은 사용자의 리뷰는 마지막 것만 센다.
     */
    @Query("""
            SELECT
              b.id AS bookId,
              b.title AS title,
              b.author AS author,
              b.thumbnailUrl AS thumbnailUrl,
              COUNT(r.id) AS reviewCount,
              AVG(CAST(r.rating AS double)) AS averageRating,
              b.createdAt AS bookCreatedAt
            FROM Review r
            JOIN r.book b
            WHERE b.deletedAt IS NULL
              AND r.createdAt >= :startInclusive
              AND r.createdAt < :endExclusive
              AND NOT EXISTS (
                SELECT 1 FROM Review newer
                WHERE newer.book = r.book
                  AND newer.user = r.user
                  AND newer.createdAt >= :startInclusive
                  AND newer.createdAt < :endExclusive
                  AND (newer.createdAt > r.createdAt
                    OR (newer.createdAt = r.createdAt AND newer.id > r.id))
              )
            GROUP BY b.id, b.title, b.author, b.thumbnailUrl, b.createdAt
            """)
    List<PopularBookRaw> findPopularBookRaw(
            @Param("startInclusive") Instant startInclusive,
            @Param("endExclusive") Instant endExclusive
    );

    /**
     * 2. 인기 리뷰 집계 원천: 기간 내 좋아요나 댓글이 있는 활성 리뷰 (작성 시점 무관, 논리 삭제된 댓글도 포함)
     */
    @Query("""
            SELECT
              r.id AS reviewId,
              b.id AS bookId,
              b.title AS bookTitle,
              b.thumbnailUrl AS bookThumbnailUrl,
              u.id AS userId,
              u.nickname AS userNickname,
              r.content AS reviewContent,
              CAST(r.rating AS double) AS reviewRating,
              COUNT(c.id) AS periodCommentCount,
              r.createdAt AS reviewCreatedAt
            FROM Review r
            JOIN r.book b
            JOIN r.user u
            LEFT JOIN Comment c
              ON c.review = r
             AND c.createdAt >= :startInclusive
             AND c.createdAt < :endExclusive
            WHERE r.deletedAt IS NULL
              AND b.deletedAt IS NULL
              AND u.deletedAt IS NULL
              AND (
                EXISTS (
                  SELECT 1 FROM ReviewLike rl
                  WHERE rl.review = r
                    AND rl.createdAt >= :startInclusive
                    AND rl.createdAt < :endExclusive
                )
                OR EXISTS (
                  SELECT 1 FROM Comment ac
                  WHERE ac.review = r
                    AND ac.createdAt >= :startInclusive
                    AND ac.createdAt < :endExclusive
                )
              )
            GROUP BY
              r.id, b.id, b.title, b.thumbnailUrl,
              u.id, u.nickname, r.content, r.rating, r.createdAt
            """)
    List<PopularReviewRaw> findPopularReviewRaw(
            @Param("startInclusive") Instant startInclusive,
            @Param("endExclusive") Instant endExclusive
    );

    @Query("""
            SELECT
              rl.review.id AS reviewId,
              COUNT(rl.id) AS likeCount
            FROM ReviewLike rl
            WHERE rl.createdAt >= :startInclusive
              AND rl.createdAt < :endExclusive
            GROUP BY rl.review.id
            """)
    List<ReviewLikeCountRaw> findPeriodReviewLikeCountsRaw(
            @Param("startInclusive") Instant startInclusive,
            @Param("endExclusive") Instant endExclusive
    );

    /**
     * 3-a. 파워 유저 집계 원천: 기간 내 작성한 리뷰별 댓글 수 (논리 삭제된 리뷰·댓글도 포함)
     */
    @Query("""
            SELECT
              u.id AS userId,
              u.nickname AS nickname,
              u.createdAt AS userCreatedAt,
              r.id AS reviewId,
              COUNT(c.id) AS reviewPeriodCommentCount
            FROM Review r
            JOIN r.user u
            LEFT JOIN Comment c
              ON c.review = r
             AND c.createdAt >= :startInclusive
             AND c.createdAt < :endExclusive
            WHERE u.deletedAt IS NULL
              AND r.createdAt >= :startInclusive
              AND r.createdAt < :endExclusive
            GROUP BY u.id, u.nickname, u.createdAt, r.id
            """)
    List<UserReviewActivityRaw> findUserReviewActivityRaw(
            @Param("startInclusive") Instant startInclusive,
            @Param("endExclusive") Instant endExclusive
    );

    @Query("""
            SELECT
              u.id AS userId,
              u.nickname AS nickname,
              u.createdAt AS userCreatedAt,
              COUNT(rl.id) AS likeCount
            FROM ReviewLike rl
            JOIN rl.user u
            WHERE u.deletedAt IS NULL
              AND rl.createdAt >= :startInclusive
              AND rl.createdAt < :endExclusive
            GROUP BY u.id, u.nickname, u.createdAt
            """)
    List<UserLikeCountRaw> findUserParticipatedLikeCountsRaw(
            @Param("startInclusive") Instant startInclusive,
            @Param("endExclusive") Instant endExclusive
    );

    /**
     * 3-b. 파워 유저 집계 원천: 기간 내 사용자가 작성한 댓글 수 (논리 삭제된 댓글도 포함)
     */
    @Query("""
            SELECT
              u.id AS userId,
              u.nickname AS nickname,
              u.createdAt AS userCreatedAt,
              COUNT(c.id) AS commentCount
            FROM Comment c
            JOIN c.user u
            WHERE u.deletedAt IS NULL
              AND c.createdAt >= :startInclusive
              AND c.createdAt < :endExclusive
            GROUP BY u.id, u.nickname, u.createdAt
            """)
    List<UserCommentCountRaw> findUserCommentCountsRaw(
            @Param("startInclusive") Instant startInclusive,
            @Param("endExclusive") Instant endExclusive
    );
}