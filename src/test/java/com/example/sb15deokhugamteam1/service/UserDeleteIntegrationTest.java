package com.example.sb15deokhugamteam1.service;

import com.example.sb15deokhugamteam1.config.JpaConfig;
import com.example.sb15deokhugamteam1.config.PasswordEncoderConfig;
import com.example.sb15deokhugamteam1.config.PostgresTestConfig;
import com.example.sb15deokhugamteam1.entity.Book;
import com.example.sb15deokhugamteam1.entity.Comment;
import com.example.sb15deokhugamteam1.entity.Review;
import com.example.sb15deokhugamteam1.entity.ReviewLike;
import com.example.sb15deokhugamteam1.entity.User;
import com.example.sb15deokhugamteam1.mapper.dto.CommentMapperImpl;
import com.example.sb15deokhugamteam1.repository.BookRepository;
import com.example.sb15deokhugamteam1.repository.CommentRepository;
import com.example.sb15deokhugamteam1.repository.ReviewLikeRepository;
import com.example.sb15deokhugamteam1.repository.ReviewQueryRepositoryImpl;
import com.example.sb15deokhugamteam1.repository.ReviewRepository;
import com.example.sb15deokhugamteam1.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = "spring.test.database.replace=NONE")
@Import({JpaConfig.class, PostgresTestConfig.class, PasswordEncoderConfig.class, UserService.class,
        ReviewService.class, ReviewQueryRepositoryImpl.class, CommentService.class, CommentMapperImpl.class})
public class UserDeleteIntegrationTest {

    // schema.sql이 password를 60자 이상으로 검사한다.
    private static final String HASH = "$2a$10$" + "a".repeat(53);

    @Autowired
    UserService userService;

    @Autowired
    UserRepository userRepository;

    @Autowired
    BookRepository bookRepository;

    @Autowired
    ReviewRepository reviewRepository;

    @Autowired
    CommentRepository commentRepository;

    @Autowired
    ReviewLikeRepository reviewLikeRepository;

    @Autowired
    EntityManager em;

    @Test
    void 물리_삭제하면_유저와_그_유저의_리뷰가_함께_지워진다() {
        User user = userRepository.save(new User("hard-delete@test.com", "tester", HASH));
        Book book = bookRepository.save(new Book("제목", "저자", "설명", "출판사",
                LocalDate.of(2020, 1, 1), "9788966260959", null));
        Review review = reviewRepository.save(new Review(book, user, "내용", 5));
        // 실제 리뷰 작성처럼 도서 통계도 올려둔다. (삭제 시 통계를 다시 빼기 때문)
        bookRepository.increaseReview(book.getId(), 5);
        em.flush();
        em.clear();

        userService.hardDelete(user.getId(), user.getId());
        em.flush();
        em.clear();

        assertThat(userRepository.findById(user.getId())).isEmpty();
        assertThat(reviewRepository.findById(review.getId())).isEmpty();
    }

    @Test
    void 논리_삭제_후_1일이_지난_유저만_지워진다() {
        User expired = new User("expired@test.com", "tester", HASH);
        ReflectionTestUtils.setField(expired, "deletedAt", Instant.now().minus(2, ChronoUnit.DAYS));
        expired = userRepository.save(expired);

        User recent = new User("recent@test.com", "tester", HASH);
        recent.softDelete();
        recent = userRepository.save(recent);

        User active = userRepository.save(new User("active@test.com", "tester", HASH));

        userService.hardDeleteExpired();
        em.flush();
        em.clear();

        assertThat(userRepository.findById(expired.getId())).isEmpty();
        assertThat(userRepository.findById(recent.getId())).isPresent();
        assertThat(userRepository.findById(active.getId())).isPresent();
    }

    @Test
    void 물리_삭제하면_그_유저가_남긴_리뷰_좋아요_댓글만큼_통계가_줄어든다() {
        User user = userRepository.save(new User("stats-user@test.com", "tester", HASH));
        User other = userRepository.save(new User("stats-other@test.com", "other", HASH));
        Book book = bookRepository.save(new Book("제목", "저자", "설명", "출판사",
                LocalDate.of(2020, 1, 1), "9788966260960", null));

        // 삭제할 유저의 리뷰(5점)와 다른 유저의 리뷰(3점)
        Review userReview = reviewRepository.save(new Review(book, user, "내 리뷰", 5));
        Review otherReview = reviewRepository.save(new Review(book, other, "남의 리뷰", 3));
        bookRepository.increaseReview(book.getId(), 5);
        bookRepository.increaseReview(book.getId(), 3);

        // 삭제할 유저가 남의 리뷰에 단 댓글과 좋아요
        commentRepository.save(new Comment(otherReview, user, "댓글"));
        reviewRepository.increaseCommentCount(otherReview.getId());
        reviewLikeRepository.save(new ReviewLike(otherReview, user));
        reviewRepository.increaseLikeCount(otherReview.getId());
        em.flush();
        em.clear();

        userService.hardDelete(user.getId(), user.getId());
        em.flush();
        em.clear();

        Book updatedBook = bookRepository.findById(book.getId()).orElseThrow();
        assertThat(updatedBook.getReviewCount()).isEqualTo(1);
        assertThat(updatedBook.getRatingSum()).isEqualTo(3);
        assertThat(updatedBook.getRating()).isEqualTo(3.0);

        Review updatedOtherReview = reviewRepository.findById(otherReview.getId()).orElseThrow();
        assertThat(updatedOtherReview.getCommentCount()).isZero();
        assertThat(updatedOtherReview.getLikeCount()).isZero();

        assertThat(reviewRepository.findById(userReview.getId())).isEmpty();
        assertThat(userRepository.findById(user.getId())).isEmpty();
    }
}
