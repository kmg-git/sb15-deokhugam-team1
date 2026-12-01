package com.example.sb15deokhugamteam1.repository;

import com.example.sb15deokhugamteam1.entity.Period;
import com.example.sb15deokhugamteam1.entity.PopularReview;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PopularReviewRepository extends JpaRepository<PopularReview, UUID> {

    // 집계 후 삭제된 대상은 조회와 개수에서 뺀다
    @Query("""
            SELECT COUNT(pr)
            FROM PopularReview pr
            WHERE pr.period = :period
              AND pr.baseDate = :baseDate
              AND EXISTS (
                SELECT 1 FROM Review r
                WHERE r.id = pr.reviewId
                  AND r.deletedAt IS NULL
                  AND r.book.deletedAt IS NULL
                  AND r.user.deletedAt IS NULL
              )
            """)
    long countByPeriodAndBaseDate(
            @Param("period") Period period,
            @Param("baseDate") LocalDate baseDate
    );

    Optional<PopularReview> findByPeriodAndBaseDateAndReviewId(
            Period period,
            LocalDate baseDate,
            UUID reviewId
    );

    boolean existsByPeriodAndBaseDateAndReviewId(
            Period period,
            LocalDate baseDate,
            UUID reviewId
    );

    List<PopularReview> findAllByPeriodAndBaseDateOrderByRankAsc(
            Period period,
            LocalDate baseDate
    );

    @Query("""
            SELECT pr
            FROM PopularReview pr
            WHERE pr.period = :period
              AND pr.baseDate = :baseDate
              AND (:cursorRank IS NULL OR pr.rank > :cursorRank)
              AND EXISTS (
                SELECT 1 FROM Review r
                WHERE r.id = pr.reviewId
                  AND r.deletedAt IS NULL
                  AND r.book.deletedAt IS NULL
                  AND r.user.deletedAt IS NULL
              )
            ORDER BY pr.rank ASC, pr.id ASC
            """)
    List<PopularReview> findRankingWithCursorAsc(
            @Param("period") Period period,
            @Param("baseDate") LocalDate baseDate,
            @Param("cursorRank") Long cursorRank,
            Pageable pageable
    );

    @Query("""
            SELECT pr
            FROM PopularReview pr
            WHERE pr.period = :period
              AND pr.baseDate = :baseDate
              AND (:cursorRank IS NULL OR pr.rank < :cursorRank)
              AND EXISTS (
                SELECT 1 FROM Review r
                WHERE r.id = pr.reviewId
                  AND r.deletedAt IS NULL
                  AND r.book.deletedAt IS NULL
                  AND r.user.deletedAt IS NULL
              )
            ORDER BY pr.rank DESC, pr.id DESC
            """)
    List<PopularReview> findRankingWithCursorDesc(
            @Param("period") Period period,
            @Param("baseDate") LocalDate baseDate,
            @Param("cursorRank") Long cursorRank,
            Pageable pageable
    );

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            DELETE FROM PopularReview pr
            WHERE pr.period = :period
              AND pr.baseDate = :baseDate
            """)
    int deleteAllByPeriodAndBaseDate(
            @Param("period") Period period,
            @Param("baseDate") LocalDate baseDate
    );

    // 보관 기간이 지났거나 원본이 물리 삭제된 순위를 지운다
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            DELETE FROM PopularReview pr
            WHERE pr.period = :period
              AND (pr.baseDate < :oldestDate
                OR NOT EXISTS (SELECT 1 FROM Review o WHERE o.id = pr.reviewId))
            """)
    void deleteExpired(
            @Param("period") Period period,
            @Param("oldestDate") LocalDate oldestDate
    );
}
