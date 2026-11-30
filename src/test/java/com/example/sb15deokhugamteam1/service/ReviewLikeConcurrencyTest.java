
package com.example.sb15deokhugamteam1.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.example.sb15deokhugamteam1.entity.Book;
import com.example.sb15deokhugamteam1.entity.Review;
import com.example.sb15deokhugamteam1.entity.User;
import com.example.sb15deokhugamteam1.repository.BookRepository;
import com.example.sb15deokhugamteam1.repository.ReviewLikeRepository;
import com.example.sb15deokhugamteam1.repository.ReviewRepository;
import com.example.sb15deokhugamteam1.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class ReviewLikeConcurrencyTest {

    @Autowired
    private ReviewService reviewService;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ReviewRepository reviewRepository;

    @Autowired
    private ReviewLikeRepository reviewLikeRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void 동시에_좋아요를_요청해도_좋아요_개수와_데이터가_일치한다()
            throws Exception {

        int threadCount = 10;

        ExecutorService executor =
                Executors.newFixedThreadPool(threadCount);

        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);

        Book book = bookRepository.saveAndFlush(
                new Book(
                        "동시성 테스트 도서",
                        "테스트 작가",
                        "테스트 설명",
                        "테스트 출판사",
                        LocalDate.of(2025, 1, 1),
                        "978" + String.format(
                                "%010d",
                                System.nanoTime() % 10_000_000_000L
                        ),
                        null
                )
        );

        User user = userRepository.saveAndFlush(
                new User(
                        "concurrency-" + UUID.randomUUID() + "@test.com",
                        "동시성테스트",
                        "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy"
                )
        );

        Review review = reviewRepository.saveAndFlush(
                new Review(book, user, "동시성 테스트 리뷰", 5)
        );

        UUID reviewId = review.getId();
        UUID userId = user.getId();

        List<Future<?>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < threadCount; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();

                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException(
                                "동시성 테스트 시작 대기 시간 초과"
                        );
                    }

                    reviewService.toggleLike(reviewId, userId);
                    return null;
                }));
            }

            assertEquals(
                    true,
                    ready.await(10, TimeUnit.SECONDS),
                    "모든 스레드가 준비되어야 한다."
            );

            start.countDown();

            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }

            Review result = reviewRepository.findById(reviewId)
                    .orElseThrow();

            long likeCount =
                    reviewLikeRepository.countByReview_IdAndUser_Id(
                            reviewId,
                            userId
                    );

            // 좋아요 요청 10회이므로 최종 상태는 취소 상태여야 한다.
            assertEquals(0, result.getLikeCount());
            assertEquals(0L, likeCount);

        } finally {
            start.countDown();
            executor.shutdownNow();

            TransactionTemplate transactionTemplate =
                    new TransactionTemplate(transactionManager);

            transactionTemplate.executeWithoutResult(status -> {
                // 리뷰를 참조하는 알림 먼저 삭제
                jdbcTemplate.update(
                        "DELETE FROM notifications WHERE review_id = ?",
                        reviewId
                );

                // 좋아요 삭제
                reviewLikeRepository.deleteAllByReviewId(reviewId);

                // 리뷰 삭제
                reviewRepository.deleteById(reviewId);

                // 사용자 삭제
                userRepository.deleteById(userId);

                // 도서 삭제
                bookRepository.deleteById(book.getId());
            });
        }
    }
}
