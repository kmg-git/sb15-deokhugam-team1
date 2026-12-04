
package com.example.sb15deokhugamteam1.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.sb15deokhugamteam1.config.JpaConfig;
import com.example.sb15deokhugamteam1.config.PostgresTestConfig;
import com.example.sb15deokhugamteam1.entity.Book;
import com.example.sb15deokhugamteam1.entity.Review;
import com.example.sb15deokhugamteam1.entity.User;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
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
        PostgresTestConfig.class
})
class ReviewCleanupRepositoryTest {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private ReviewRepository reviewRepository;

    private User targetUser;
    private User otherUser;
    private Book book;

    private static final String TEST_PASSWORD =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    @BeforeEach
    void setUp() {
        Instant now = Instant.now();

        targetUser = createTestUser(
                "target@example.com",
                "삭제대상",
                now
        );

        otherUser = createTestUser(
                "other@example.com",
                "다른사용자",
                now
        );

        book = new Book(
                "테스트 도서",
                "테스트 작가",
                "테스트 설명",
                "테스트 출판사",
                LocalDate.of(2026, 1, 1),
                "9781234567890",
                null
        );

        setAuditFields(book, now);

        entityManager.persist(book);
        entityManager.flush();
    }

    @Test
    @DisplayName("사용자 삭제 전 활성 리뷰 통계를 도서에서 차감한다")
    void cleanupUserData_decreasesBookStatistics() {
        Review targetReview = saveReview(
                targetUser,
                "삭제 대상 리뷰",
                3
        );

        Review otherReview = saveReview(
                otherUser,
                "다른 사용자 리뷰",
                4
        );

        setBookStatistics(2, 7, 3.5);

        entityManager.flush();
        entityManager.clear();

        reviewRepository.cleanupUserData(targetUser.getId());

        entityManager.flush();
        entityManager.clear();

        Object[] statistics = (Object[]) entityManager.createNativeQuery("""
            SELECT review_count, rating_sum, rating
            FROM books
            WHERE id = :bookId
            """)
                .setParameter("bookId", book.getId())
                .getSingleResult();

        assertThat(((Number) statistics[0]).intValue()).isEqualTo(1);
        assertThat(((Number) statistics[1]).longValue()).isEqualTo(4L);
        assertThat(((Number) statistics[2]).doubleValue()).isEqualTo(4.0);

        assertThat(targetReview.getId()).isNotNull();
        assertThat(otherReview.getId()).isNotNull();
    }

    @Test
    @DisplayName("사용자가 다른 사람의 리뷰에 누른 좋아요 수를 차감한다")
    void cleanupUserData_decreasesOtherUsersReviewLikeCount() {
        Review otherReview = saveReview(
                otherUser,
                "다른 사용자 리뷰",
                4
        );

        setReviewLikeCount(otherReview.getId(), 3);

        saveLike(otherReview.getId(), targetUser.getId());
        saveLike(otherReview.getId(), otherUser.getId());

        entityManager.flush();
        entityManager.clear();

        reviewRepository.cleanupUserData(targetUser.getId());

        entityManager.flush();
        entityManager.clear();

        Integer likeCount = (Integer) entityManager.createNativeQuery("""
                SELECT like_count
                FROM reviews
                WHERE id = :reviewId
                """)
                .setParameter("reviewId", otherReview.getId())
                .getSingleResult();

        assertThat(likeCount).isEqualTo(2);
    }

    @Test
    @DisplayName("소프트 삭제 리뷰는 도서 통계에서 차감하지 않는다")
    void cleanupUserData_ignoresSoftDeletedReviews() {
        Review deletedReview = saveReview(
                targetUser,
                "삭제된 리뷰",
                5
        );

        setReviewDeletedAt(deletedReview.getId());

        setBookStatistics(1, 5, 5.0);

        entityManager.flush();
        entityManager.clear();

        reviewRepository.cleanupUserData(targetUser.getId());

        entityManager.flush();
        entityManager.clear();

        Object[] statistics = (Object[]) entityManager.createNativeQuery("""
                SELECT review_count, rating_sum, rating
                FROM books
                WHERE id = :bookId
                """)
                .setParameter("bookId", book.getId())
                .getSingleResult();

        assertThat(((Number) statistics[0]).intValue()).isEqualTo(1);
        assertThat(((Number) statistics[1]).longValue()).isEqualTo(5L);
        assertThat(((Number) statistics[2]).doubleValue()).isEqualTo(5.0);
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

    private Review saveReview(
            User user,
            String content,
            Integer rating
    ) {
        Review review = new Review(
                book,
                user,
                content,
                rating
        );

        setAuditFields(review, Instant.now());

        entityManager.persist(review);
        entityManager.flush();

        return review;
    }

    private void saveLike(UUID reviewId, UUID userId) {
        entityManager.createNativeQuery("""
                INSERT INTO review_likes (
                    id,
                    review_id,
                    user_id,
                    created_at
                )
                VALUES (
                    :id,
                    :reviewId,
                    :userId,
                    :createdAt
                )
                """)
                .setParameter("id", UUID.randomUUID())
                .setParameter("reviewId", reviewId)
                .setParameter("userId", userId)
                .setParameter("createdAt", Instant.now())
                .executeUpdate();
    }

    private void setBookStatistics(
            int reviewCount,
            long ratingSum,
            double rating
    ) {
        entityManager.createNativeQuery("""
                UPDATE books
                SET review_count = :reviewCount,
                    rating_sum = :ratingSum,
                    rating = :rating
                WHERE id = :bookId
                """)
                .setParameter("reviewCount", reviewCount)
                .setParameter("ratingSum", ratingSum)
                .setParameter("rating", rating)
                .setParameter("bookId", book.getId())
                .executeUpdate();
    }

    private void setReviewLikeCount(UUID reviewId, int likeCount) {
        entityManager.createNativeQuery("""
                UPDATE reviews
                SET like_count = :likeCount
                WHERE id = :reviewId
                """)
                .setParameter("likeCount", likeCount)
                .setParameter("reviewId", reviewId)
                .executeUpdate();
    }

    private void setReviewDeletedAt(UUID reviewId) {
        entityManager.createNativeQuery("""
                UPDATE reviews
                SET deleted_at = :deletedAt
                WHERE id = :reviewId
                """)
                .setParameter("deletedAt", Instant.now())
                .setParameter("reviewId", reviewId)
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
