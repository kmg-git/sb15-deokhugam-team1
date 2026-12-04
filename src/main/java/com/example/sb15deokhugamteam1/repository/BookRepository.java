package com.example.sb15deokhugamteam1.repository;

import com.example.sb15deokhugamteam1.entity.Book;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface BookRepository extends JpaRepository<Book, UUID>, BookQueryRepository {

    Optional<Book> findByIdAndDeletedAtIsNull(UUID id);

    boolean existsByIsbnAndDeletedAtIsNull(String isbn);

    // ── 리뷰 집계: 읽고-계산하고-쓰기 대신 UPDATE 한 문장으로 처리해 동시 요청에도 값이 유실되지 않게 한다.
    //    SET 절의 오른쪽 값은 모두 "갱신 전" 행 기준으로 계산된다.
    //    반환값은 갱신된 행 수. 0이면 대상 도서가 없거나 삭제된 상태.

    /** 리뷰 작성 시 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Book b
               set b.reviewCount = b.reviewCount + 1,
                   b.ratingSum   = b.ratingSum + :rating,
                   b.rating      = cast(b.ratingSum + :rating as double) / (b.reviewCount + 1)
             where b.id = :bookId
               and b.deletedAt is null
            """)
    int increaseReview(@Param("bookId") UUID bookId, @Param("rating") int rating);

    /** 리뷰 삭제 시 (논리·물리 모두) */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Book b
               set b.reviewCount = b.reviewCount - 1,
                   b.ratingSum   = b.ratingSum - :rating,
                   b.rating      = case when b.reviewCount - 1 = 0 then 0.0
                                        else cast(b.ratingSum - :rating as double) / (b.reviewCount - 1) end
             where b.id = :bookId
               and b.reviewCount > 0
            """)
    int decreaseReview(@Param("bookId") UUID bookId, @Param("rating") int rating);

    /** 리뷰 평점 수정 시: diff = 새 평점 - 옛 평점 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Book b
               set b.ratingSum = b.ratingSum + :diff,
                   b.rating    = cast(b.ratingSum + :diff as double) / b.reviewCount
             where b.id = :bookId
               and b.reviewCount > 0
            """)
    int changeReviewRating(@Param("bookId") UUID bookId, @Param("diff") int diff);

    // ── 사용자 물리 삭제 시: 사용자의 리뷰는 DB의 ON DELETE CASCADE로 지워져 위 메서드를 거치지 않는다.
    //    그래서 사용자를 지우기 "전에", 같은 트랜잭션에서 아래 메서드로 도서 통계를 먼저 줄여야 한다.
    //    (지운 뒤에는 어떤 책에서 몇 개, 몇 점이 빠졌는지 알 수 없다)
    //    논리 삭제된 리뷰는 삭제할 때 이미 통계에서 뺐으므로 다시 빼지 않는다.
    //    반환값은 갱신된 도서 수.

    /** 사용자 한 명 물리 삭제 직전 (UserService.hardDelete) */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            update books b
               set review_count = greatest(b.review_count - r.cnt, 0),
                   rating_sum   = greatest(b.rating_sum - r.total, 0),
                   rating       = case when b.review_count - r.cnt <= 0 then 0
                                       else cast(b.rating_sum - r.total as double precision)
                                            / (b.review_count - r.cnt) end
              from (select book_id, count(*) as cnt, sum(rating) as total
                      from reviews
                     where user_id = :userId
                       and deleted_at is null
                     group by book_id) r
             where b.id = r.book_id
            """, nativeQuery = true)
    int decreaseReviewsOfUser(@Param("userId") UUID userId);

    /** 논리 삭제 후 기한이 지난 사용자 일괄 물리 삭제 직전 (UserService.hardDeleteExpired). 기준 시각은 삭제 쿼리와 같은 값을 넘긴다 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            update books b
               set review_count = greatest(b.review_count - r.cnt, 0),
                   rating_sum   = greatest(b.rating_sum - r.total, 0),
                   rating       = case when b.review_count - r.cnt <= 0 then 0
                                       else cast(b.rating_sum - r.total as double precision)
                                            / (b.review_count - r.cnt) end
              from (select rv.book_id, count(*) as cnt, sum(rv.rating) as total
                      from reviews rv
                      join users u on u.id = rv.user_id
                     where u.deleted_at < :threshold
                       and rv.deleted_at is null
                     group by rv.book_id) r
             where b.id = r.book_id
            """, nativeQuery = true)
    int decreaseReviewsOfUsersDeletedBefore(@Param("threshold") Instant threshold);
}
