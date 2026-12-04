package com.example.sb15deokhugamteam1.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.sb15deokhugamteam1.config.PostgresTestConfig;
import com.example.sb15deokhugamteam1.entity.Book;
import com.example.sb15deokhugamteam1.entity.Review;
import com.example.sb15deokhugamteam1.entity.User;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

/**
 * 사용자 물리 삭제 직전에 그 사용자의 리뷰만큼 도서 통계를 줄이는지 확인한다.
 * <p>
 * 준비: 탈퇴할 사용자 A, 남는 사용자 B
 * - 책1: A 4점, B 5점          → A를 빼면 1개, 5점
 * - 책2: A 2점                 → A를 빼면 0개, 0점
 * - 책3: A 3점(이미 논리 삭제)  → 이미 통계에서 빠져 있으므로 그대로 0개
 */
@SpringBootTest
@Import(PostgresTestConfig.class)
@Transactional
class BookRepositoryUserDeleteStatsTest {

    private static final String HASH = "$2a$10$" + "a".repeat(53);

    @Autowired
    BookRepository bookRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    ReviewRepository reviewRepository;

    @Autowired
    EntityManager em;

    private UUID userA;
    private UUID book1;
    private UUID book2;
    private UUID book3;

    @BeforeEach
    void setUp() {
        User a = userRepository.save(new User("a@test.com", "탈퇴자", HASH));
        User b = userRepository.save(new User("b@test.com", "남는사람", HASH));
        Book b1 = bookRepository.save(book("9788966260959"));
        Book b2 = bookRepository.save(book("9788966260966"));
        Book b3 = bookRepository.save(book("9788966260973"));

        reviewRepository.save(new Review(b1, a, "A의 리뷰", 4));
        reviewRepository.save(new Review(b1, b, "B의 리뷰", 5));
        reviewRepository.save(new Review(b2, a, "A의 리뷰", 2));
        Review deleted = reviewRepository.save(new Review(b3, a, "A가 지운 리뷰", 3));
        deleted.softDelete();
        em.flush();

        userA = a.getId();
        book1 = b1.getId();
        book2 = b2.getId();
        book3 = b3.getId();

        // 실제 서비스처럼 리뷰 작성·삭제 때 통계를 맞춰 둔다
        bookRepository.increaseReview(book1, 4);
        bookRepository.increaseReview(book1, 5);
        bookRepository.increaseReview(book2, 2);
        bookRepository.increaseReview(book3, 3);
        bookRepository.decreaseReview(book3, 3);
    }

    @Test
    @DisplayName("사용자 한 명의 살아 있는 리뷰만큼 도서 통계를 줄인다")
    void decreaseReviewsOfUser() {
        int updated = bookRepository.decreaseReviewsOfUser(userA);

        assertThat(updated).isEqualTo(2);
        assertStats(book1, 1, 5, 5.0);
        assertStats(book2, 0, 0, 0.0);
        assertStats(book3, 0, 0, 0.0);
    }

    @Test
    @DisplayName("기한이 지난 탈퇴 사용자들의 살아 있는 리뷰만큼 도서 통계를 줄인다")
    void decreaseReviewsOfUsersDeletedBefore() {
        User a = userRepository.findById(userA).orElseThrow();
        ReflectionTestUtils.setField(a, "deletedAt", Instant.now().minus(2, ChronoUnit.DAYS));
        em.flush();

        int updated = bookRepository.decreaseReviewsOfUsersDeletedBefore(
                Instant.now().minus(1, ChronoUnit.DAYS));

        assertThat(updated).isEqualTo(2);
        assertStats(book1, 1, 5, 5.0);
        assertStats(book2, 0, 0, 0.0);
        assertStats(book3, 0, 0, 0.0);
    }

    @Test
    @DisplayName("기한이 지나지 않은 탈퇴 사용자의 리뷰는 통계에서 빼지 않는다")
    void notExpiredUserIsIgnored() {
        User a = userRepository.findById(userA).orElseThrow();
        a.softDelete();
        em.flush();

        int updated = bookRepository.decreaseReviewsOfUsersDeletedBefore(
                Instant.now().minus(1, ChronoUnit.DAYS));

        assertThat(updated).isZero();
        assertStats(book1, 2, 9, 4.5);
        assertStats(book2, 1, 2, 2.0);
    }

    private void assertStats(UUID bookId, int reviewCount, long ratingSum, double rating) {
        Book book = bookRepository.findById(bookId).orElseThrow();
        assertThat(book.getReviewCount()).isEqualTo(reviewCount);
        assertThat(book.getRatingSum()).isEqualTo(ratingSum);
        assertThat(book.getRating()).isEqualTo(rating);
    }

    private static Book book(String isbn) {
        return new Book("제목", "저자", "설명", "출판사", LocalDate.of(2020, 1, 1), isbn, null);
    }
}
