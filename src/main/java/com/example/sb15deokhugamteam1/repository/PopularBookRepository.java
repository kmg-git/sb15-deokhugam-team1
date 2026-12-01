package com.example.sb15deokhugamteam1.repository;

import com.example.sb15deokhugamteam1.entity.Period;
import com.example.sb15deokhugamteam1.entity.PopularBook;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PopularBookRepository extends JpaRepository<PopularBook, UUID> {

    // 집계 후 삭제된 대상은 조회와 개수에서 뺀다
    @Query("""
            SELECT COUNT(pb)
            FROM PopularBook pb
            WHERE pb.period = :period
              AND pb.baseDate = :baseDate
              AND EXISTS (
                SELECT 1 FROM Book b
                WHERE b.id = pb.bookId AND b.deletedAt IS NULL
              )
            """)
    long countByPeriodAndBaseDate(
            @Param("period") Period period,
            @Param("baseDate") LocalDate baseDate
    );

    Optional<PopularBook> findByPeriodAndBaseDateAndBookId(
            Period period,
            LocalDate baseDate,
            UUID bookId
    );

    boolean existsByPeriodAndBaseDateAndBookId(
            Period period,
            LocalDate baseDate,
            UUID bookId
    );

    List<PopularBook> findAllByPeriodAndBaseDateOrderByRankAsc(
            Period period,
            LocalDate baseDate
    );

    @Query("""
            SELECT pb
            FROM PopularBook pb
            WHERE pb.period = :period
              AND pb.baseDate = :baseDate
              AND (:cursorRank IS NULL OR pb.rank > :cursorRank)
              AND EXISTS (
                SELECT 1 FROM Book b
                WHERE b.id = pb.bookId AND b.deletedAt IS NULL
              )
            ORDER BY pb.rank ASC, pb.id ASC
            """)
    List<PopularBook> findRankingWithCursorAsc(
            @Param("period") Period period,
            @Param("baseDate") LocalDate baseDate,
            @Param("cursorRank") Long cursorRank,
            Pageable pageable
    );

    @Query("""
            SELECT pb
            FROM PopularBook pb
            WHERE pb.period = :period
              AND pb.baseDate = :baseDate
              AND (:cursorRank IS NULL OR pb.rank < :cursorRank)
              AND EXISTS (
                SELECT 1 FROM Book b
                WHERE b.id = pb.bookId AND b.deletedAt IS NULL
              )
            ORDER BY pb.rank DESC, pb.id DESC
            """)
    List<PopularBook> findRankingWithCursorDesc(
            @Param("period") Period period,
            @Param("baseDate") LocalDate baseDate,
            @Param("cursorRank") Long cursorRank,
            Pageable pageable
    );

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            DELETE FROM PopularBook pb
            WHERE pb.period = :period
              AND pb.baseDate = :baseDate
            """)
    void deleteAllByPeriodAndBaseDate(
            @Param("period") Period period,
            @Param("baseDate") LocalDate baseDate
    );

    // 보관 기간이 지났거나 원본이 물리 삭제된 순위를 지운다
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            DELETE FROM PopularBook pb
            WHERE pb.period = :period
              AND (pb.baseDate < :oldestDate
                OR NOT EXISTS (SELECT 1 FROM Book o WHERE o.id = pb.bookId))
            """)
    void deleteExpired(
            @Param("period") Period period,
            @Param("oldestDate") LocalDate oldestDate
    );
}
