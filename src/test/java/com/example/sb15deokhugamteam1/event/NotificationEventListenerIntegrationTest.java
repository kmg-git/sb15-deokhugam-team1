package com.example.sb15deokhugamteam1.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.example.sb15deokhugamteam1.config.PostgresTestConfig;
import com.example.sb15deokhugamteam1.dto.response.NotificationDto;
import com.example.sb15deokhugamteam1.entity.Book;
import com.example.sb15deokhugamteam1.entity.Period;
import com.example.sb15deokhugamteam1.entity.Review;
import com.example.sb15deokhugamteam1.entity.User;
import com.example.sb15deokhugamteam1.repository.BookRepository;
import com.example.sb15deokhugamteam1.repository.NotificationRepository;
import com.example.sb15deokhugamteam1.repository.ReviewRepository;
import com.example.sb15deokhugamteam1.repository.UserRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 실제 스프링 컨텍스트와 DB로, 이벤트를 발행했을 때 알림이 "언제" 만들어지는지 확인한다(Docker 필요).
//  - 발행한 쪽의 트랜잭션이 커밋된 뒤에만 알림이 만들어진다 (AFTER_COMMIT)
//  - 트랜잭션이 없는 곳에서 발행해도 알림이 만들어진다 (fallbackExecution)
//  - 알림 생성이 실패해도 발행한 쪽에는 예외가 전달되지 않는다
//
// 클래스에 @Transactional을 붙이지 않는다. 붙이면 테스트가 끝날 때까지 커밋되지 않아 AFTER_COMMIT을 확인할 수 없다.
// 대신 실제로 커밋된 데이터를 @AfterEach에서 직접 지운다.

@SpringBootTest(properties = {"spring.jpa.hibernate.ddl-auto=none", "spring.sql.init.mode=always"})
@Import(PostgresTestConfig.class)
public class NotificationEventListenerIntegrationTest {

    // schema.sql이 password를 60자 이상으로 검사한다.
    private static final String HASH = "$2a$10$" + "a".repeat(53);

    // 정리할 때 알림을 한 번에 가져올 최대 개수(이 테스트에서 만드는 알림은 몇 개 안 된다)
    private static final int CLEANUP_LIMIT = 100;
    private static final String HASH = "$2a$10$" + "a".repeat(53);

    @Autowired
    ApplicationEventPublisher eventPublisher;

    @Autowired
    PlatformTransactionManager transactionManager;

    @Autowired
    NotificationRepository notificationRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    BookRepository bookRepository;

    @Autowired
    ReviewRepository reviewRepository;

    // 이벤트를 "트랜잭션 안에서" 발행하기 위한 도구. 블록이 정상 종료되면 커밋하고, rollbackOnly를 표시하면 롤백한다
    private TransactionTemplate transactionTemplate;

    private User author;
    private User actor;
    private Book book;
    private Review review;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);

        // 실제로 커밋되는 데이터라서, 다른 테스트와 겹치지 않도록 이메일·닉네임에 임의의 값을 붙인다
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        author = userRepository.save(new User("author-" + suffix + "@test.com", "작성자" + suffix, HASH));
        actor = userRepository.save(new User("actor-" + suffix + "@test.com", "행동자" + suffix, HASH));
        book = bookRepository.save(
                new Book("제목", "저자", "설명", "출판사", LocalDate.of(2026, 1, 1), null, null));
        review = reviewRepository.save(new Review(book, author, "리뷰 내용", 5));
    }

    @AfterEach
    void tearDown() {
        // 외래 키 순서대로 지운다: 알림 → 리뷰 → 도서 → 사용자
        List<UUID> notificationIds = notificationRepository
                .findPage(author.getId(), Sort.Direction.DESC, null, null, CLEANUP_LIMIT)
                .stream()
                .map(NotificationDto::id)
                .toList();
        notificationRepository.deleteAllByIdInBatch(notificationIds);
        reviewRepository.deleteAllByIdInBatch(List.of(review.getId()));
        bookRepository.deleteAllByIdInBatch(List.of(book.getId()));
        userRepository.deleteAllByIdInBatch(List.of(author.getId(), actor.getId()));
    }

    @Test
    @DisplayName("이벤트를 발행한 트랜잭션이 커밋되면 알림이 만들어진다")
    void createsNotificationAfterCommit() {
        transactionTemplate.executeWithoutResult(status ->
                eventPublisher.publishEvent(likedEvent(review.getId())));

        assertThat(notificationRepository.countByUserId(author.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("이벤트를 발행한 트랜잭션이 롤백되면 알림이 만들어지지 않는다")
    void doesNotCreateNotificationOnRollback() {
        transactionTemplate.executeWithoutResult(status -> {
            eventPublisher.publishEvent(likedEvent(review.getId()));
            // 좋아요 저장이 취소되는 상황. 취소된 좋아요에 대한 알림이 남으면 안 된다
            status.setRollbackOnly();
        });

        assertThat(notificationRepository.countByUserId(author.getId())).isZero();
    }

    @Test
    @DisplayName("트랜잭션 없이 이벤트를 발행해도 알림이 만들어진다")
    void createsNotificationWithoutTransaction() {
        // 배치처럼 트랜잭션 밖에서 발행하는 경우. fallbackExecution이 없으면 이벤트가 그냥 버려진다
        eventPublisher.publishEvent(likedEvent(review.getId()));

        assertThat(notificationRepository.countByUserId(author.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("좋아요·댓글·인기 리뷰 이벤트를 모두 받아 알림을 만든다")
    void createsNotificationForEveryEventType() {
        transactionTemplate.executeWithoutResult(status -> {
            eventPublisher.publishEvent(likedEvent(review.getId()));
            eventPublisher.publishEvent(
                    new CommentCreatedEvent(review.getId(), author.getId(), actor.getId(), actor.getNickname()));
            eventPublisher.publishEvent(
                    new PopularReviewRankedEvent(review.getId(), author.getId(), Period.DAILY, 1L));
        });

        assertThat(notificationRepository.countByUserId(author.getId())).isEqualTo(3);
    }

    @Test
    @DisplayName("알림 생성이 실패해도 발행한 쪽에 예외가 전달되지 않는다")
    void doesNotPropagateFailureToPublisher() {
        // 존재하지 않는 리뷰 id라서 알림을 저장할 때 DB 외래 키 오류가 난다
        UUID missingReviewId = UUID.randomUUID();

        // 좋아요 자체는 이미 커밋됐으므로, 알림 오류 때문에 좋아요 요청이 실패로 보이면 안 된다
        assertThatCode(() -> transactionTemplate.executeWithoutResult(status ->
                eventPublisher.publishEvent(likedEvent(missingReviewId))))
                .doesNotThrowAnyException();

        assertThat(notificationRepository.countByUserId(author.getId())).isZero();
    }

    // ───────── 테스트 준비용 메서드 ─────────

    /** actor가 author의 리뷰에 좋아요를 누른 이벤트를 만든다 */
    private ReviewLikedEvent likedEvent(UUID reviewId) {
        return new ReviewLikedEvent(reviewId, author.getId(), actor.getId(), actor.getNickname());
    }
}
