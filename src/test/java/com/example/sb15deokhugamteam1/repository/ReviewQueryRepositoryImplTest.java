
package com.example.sb15deokhugamteam1.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.sb15deokhugamteam1.config.JpaConfig;
import com.example.sb15deokhugamteam1.config.PostgresTestConfig;
import com.example.sb15deokhugamteam1.entity.Book;
import com.example.sb15deokhugamteam1.entity.Review;
import com.example.sb15deokhugamteam1.entity.User;
import com.example.sb15deokhugamteam1.exception.review.InvalidReviewQueryException;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.util.ReflectionTestUtils;

@DataJpaTest(properties = "spring.test.database.replace=NONE")
@Import({
        JpaConfig.class,
        PostgresTestConfig.class,
        ReviewQueryRepositoryImpl.class
})
class ReviewQueryRepositoryImplTest {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private ReviewQueryRepositoryImpl reviewQueryRepository;

    private UUID userId;
    private UUID bookId;

    private static final String TEST_PASSWORD =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    @BeforeEach
    void setUp() {
        Instant now = Instant.now();

        Book book = new Book(
                "테스트 도서",
                "테스트 작가",
                "테스트 설명",
                "테스트 출판사",
                LocalDate.of(2026, 1, 1),
                "9781234567890",
                null
        );

        User user = createTestUser(
                "test@example.com",
                "테스트유저",
                now
        );

        setAuditFields(book, now);

        entityManager.persist(book);
        entityManager.flush();

        userId = user.getId();
        bookId = book.getId();

        saveReview(
                book,
                user,
                "첫 번째 리뷰",
                3,
                Instant.parse("2026-11-25T10:00:00Z")
        );

        User secondUser = createTestUser(
                "second@example.com",
                "두번째유저",
                now
        );

        saveReview(
                book,
                secondUser,
                "두 번째 리뷰",
                4,
                Instant.parse("2026-11-26T10:00:00Z")
        );

        User thirdUser = createTestUser(
                "third@example.com",
                "세번째유저",
                now
        );

        saveReview(
                book,
                thirdUser,
                "세 번째 리뷰",
                5,
                Instant.parse("2026-11-27T10:00:00Z")
        );

        entityManager.flush();
        entityManager.clear();
    }

    @Test
    @DisplayName("최신순 검색과 커서 페이지 조회가 정상 동작한다")
    void searchReviews_createdAtCursor_returnsNextPage() {
        List<Review> firstPage = reviewQueryRepository.searchReviews(
                null,
                bookId,
                null,
                "createdAt",
                "DESC",
                null,
                null,
                1
        );

        assertThat(firstPage).hasSize(2);
        assertThat(firstPage.get(0).getContent())
                .isEqualTo("세 번째 리뷰");

        Review lastReview = firstPage.get(0);

        String cursor = lastReview.getCreatedAt()
                + "|" + lastReview.getId();

        List<Review> secondPage = reviewQueryRepository.searchReviews(
                null,
                bookId,
                null,
                "createdAt",
                "DESC",
                cursor,
                lastReview.getCreatedAt(),
                1
        );

        assertThat(secondPage)
                .extracting(Review::getContent)
                .containsExactly("두 번째 리뷰", "첫 번째 리뷰");
    }

    @Test
    @DisplayName("평점 내림차순 검색과 커서 페이지 조회가 정상 동작한다")
    void searchReviews_ratingCursor_returnsNextPage() {
        List<Review> firstPage = reviewQueryRepository.searchReviews(
                null,
                bookId,
                null,
                "rating",
                "DESC",
                null,
                null,
                1
        );

        assertThat(firstPage).hasSize(2);
        assertThat(firstPage.get(0).getRating()).isEqualTo(5);

        Review lastReview = firstPage.get(0);

        String cursor = lastReview.getRating()
                + "|" + lastReview.getCreatedAt()
                + "|" + lastReview.getId();

        List<Review> secondPage = reviewQueryRepository.searchReviews(
                null,
                bookId,
                null,
                "rating",
                "DESC",
                cursor,
                lastReview.getCreatedAt(),
                1
        );

        assertThat(secondPage)
                .extracting(Review::getRating)
                .containsExactly(4, 3);
    }

    @Test
    @DisplayName("검색 조건에 맞는 리뷰 개수를 조회한다")
    void countReviews_returnsMatchingCount() {
        long count = reviewQueryRepository.countReviews(
                null,
                bookId,
                "두 번째"
        );

        assertThat(count).isEqualTo(1);
    }

    @Test
    @DisplayName("평점 오름차순 검색과 커서 페이지 조회가 정상 동작한다")
    void searchReviews_ratingAscCursor_returnsNextPage() {
        List<Review> firstPage = reviewQueryRepository.searchReviews(
                null,
                bookId,
                null,
                "rating",
                "ASC",
                null,
                null,
                1
        );

        assertThat(firstPage).hasSize(2);
        assertThat(firstPage.get(0).getRating()).isEqualTo(3);

        Review lastReview = firstPage.get(0);

        String cursor = lastReview.getRating()
                + "|" + lastReview.getCreatedAt()
                + "|" + lastReview.getId();

        List<Review> secondPage = reviewQueryRepository.searchReviews(
                null,
                bookId,
                null,
                "rating",
                "ASC",
                cursor,
                lastReview.getCreatedAt(),
                1
        );

        assertThat(secondPage)
                .extracting(Review::getRating)
                .containsExactly(4, 5);
    }

    @Test
    @DisplayName("평점 커서가 1~5 범위를 벗어나면 예외가 발생한다")
    void searchReviews_invalidRatingCursor_throwsException() {
        String cursor = "6|2026-11-27T10:00:00Z|"
                + UUID.randomUUID();

        assertThatThrownBy(() ->
                reviewQueryRepository.searchReviews(
                        null,
                        bookId,
                        null,
                        "rating",
                        "DESC",
                        cursor,
                        null,
                        1
                )
        ).isInstanceOf(InvalidReviewQueryException.class)
                .satisfies(exception ->
                        assertThat(
                                ((InvalidReviewQueryException) exception).getDetails()
                        ).containsEntry(
                                "reason",
                                "평점 커서는 1~5 범위만 허용합니다."
                        )
                );
    }

    @Test
    @DisplayName("커서와 보조 커서가 일치하지 않으면 예외가 발생한다")
    void searchReviews_mismatchedAfter_throwsException() {
        String cursor = "5|2026-11-27T10:00:00Z|"
                + UUID.randomUUID();

        Instant differentAfter =
                Instant.parse("2026-11-26T10:00:00Z");

        assertThatThrownBy(() ->
                reviewQueryRepository.searchReviews(
                        null,
                        bookId,
                        null,
                        "rating",
                        "DESC",
                        cursor,
                        differentAfter,
                        1
                )
        ).isInstanceOf(InvalidReviewQueryException.class)
                .satisfies(exception ->
                        assertThat(
                                ((InvalidReviewQueryException) exception).getDetails()
                        ).containsEntry(
                                "reason",
                                "커서와 보조 커서가 일치하지 않습니다."
                        )
                );
    }

    private User createTestUser(
            String email,
            String nickname,
            Instant createdAt
    ) {
        User user = new User(
                email,
                nickname,
                TEST_PASSWORD
        );

        setAuditFields(user, createdAt);

        entityManager.persist(user);
        entityManager.flush();

        return user;
    }

    private void saveReview(
            Book book,
            User user,
            String content,
            Integer rating,
            Instant createdAt
    ) {
        Review review = new Review(book, user, content, rating);

        setAuditFields(review, createdAt);

        entityManager.persist(review);
        entityManager.flush();

        entityManager.createNativeQuery("""
                UPDATE reviews
                SET created_at = :createdAt,
                    updated_at = :updatedAt
                WHERE id = :id
                """)
                .setParameter("createdAt", createdAt)
                .setParameter("updatedAt", createdAt)
                .setParameter("id", review.getId())
                .executeUpdate();
    }

    private void setAuditFields(Object entity, Instant createdAt) {
        ReflectionTestUtils.setField(
                entity,
                "createdAt",
                createdAt
        );

        ReflectionTestUtils.setField(
                entity,
                "updatedAt",
                createdAt
        );
    }
}
