package com.example.sb15deokhugamteam1.repository;

import com.example.sb15deokhugamteam1.entity.Period;
import com.example.sb15deokhugamteam1.entity.PowerUser;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PowerUserRepository extends JpaRepository<PowerUser, UUID> {

    // 집계 후 삭제된 대상은 조회와 개수에서 뺀다
    @Query("""
            SELECT COUNT(pu)
            FROM PowerUser pu
            WHERE pu.period = :period
              AND pu.baseDate = :baseDate
              AND EXISTS (
                SELECT 1 FROM User u
                WHERE u.id = pu.userId AND u.deletedAt IS NULL
              )
            """)
    long countByPeriodAndBaseDate(
            @Param("period") Period period,
            @Param("baseDate") LocalDate baseDate
    );

    Optional<PowerUser> findByPeriodAndBaseDateAndUserId(
            Period period,
            LocalDate baseDate,
            UUID userId
    );

    boolean existsByPeriodAndBaseDateAndUserId(
            Period period,
            LocalDate baseDate,
            UUID userId
    );

    List<PowerUser> findAllByPeriodAndBaseDateOrderByRankAsc(
            Period period,
            LocalDate baseDate
    );

    @Query("""
            SELECT pu
            FROM PowerUser pu
            WHERE pu.period = :period
              AND pu.baseDate = :baseDate
              AND (:cursorRank IS NULL OR pu.rank > :cursorRank)
              AND EXISTS (
                SELECT 1 FROM User u
                WHERE u.id = pu.userId AND u.deletedAt IS NULL
              )
            ORDER BY pu.rank ASC, pu.id ASC
            """)
    List<PowerUser> findRankingWithCursorAsc(
            @Param("period") Period period,
            @Param("baseDate") LocalDate baseDate,
            @Param("cursorRank") Long cursorRank,
            Pageable pageable
    );

    @Query("""
            SELECT pu
            FROM PowerUser pu
            WHERE pu.period = :period
              AND pu.baseDate = :baseDate
              AND (:cursorRank IS NULL OR pu.rank < :cursorRank)
              AND EXISTS (
                SELECT 1 FROM User u
                WHERE u.id = pu.userId AND u.deletedAt IS NULL
              )
            ORDER BY pu.rank DESC, pu.id DESC
            """)
    List<PowerUser> findRankingWithCursorDesc(
            @Param("period") Period period,
            @Param("baseDate") LocalDate baseDate,
            @Param("cursorRank") Long cursorRank,
            Pageable pageable
    );

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            DELETE FROM PowerUser pu
            WHERE pu.period = :period
              AND pu.baseDate = :baseDate
            """)
    void deleteAllByPeriodAndBaseDate(
            @Param("period") Period period,
            @Param("baseDate") LocalDate baseDate
    );

    // 보관 기간이 지났거나 원본이 물리 삭제된 순위를 지운다
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            DELETE FROM PowerUser pu
            WHERE pu.period = :period
              AND (pu.baseDate < :oldestDate
                OR NOT EXISTS (SELECT 1 FROM User o WHERE o.id = pu.userId))
            """)
    void deleteExpired(
            @Param("period") Period period,
            @Param("oldestDate") LocalDate oldestDate
    );
}
