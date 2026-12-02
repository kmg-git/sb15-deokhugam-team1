package com.example.sb15deokhugamteam1.event;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;

import com.example.sb15deokhugamteam1.entity.Period;
import com.example.sb15deokhugamteam1.service.NotificationService;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;

// 리스너가 이벤트를 알맞은 서비스 메서드로 넘기는지, 본인에게는 알림을 만들지 않는지,
// 알림 생성이 실패해도 예외를 밖으로 던지지 않는지 확인한다.
// 커밋 시점에 실행되는지(AFTER_COMMIT) 같은 트랜잭션 동작은 NotificationEventListenerIntegrationTest에서 확인한다.
@ExtendWith(MockitoExtension.class)
public class NotificationEventListenerTest {

    private static final UUID REVIEW_ID = UUID.randomUUID();
    private static final UUID AUTHOR_ID = UUID.randomUUID();
    private static final UUID OTHER_ID = UUID.randomUUID();
    private static final String NICKNAME = "닉네임";
    private static final long RANK = 3L;

    @Mock
    NotificationService notificationService;

    NotificationEventListener listener;

    @BeforeEach
    void setUp() {
        // 이벤트 값 검사는 진짜 검사기를 쓴다(@NotNull이 실제로 동작하는지까지 확인하기 위해서)
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        listener = new NotificationEventListener(notificationService, validator);
    }

    // ───────── 좋아요 ─────────

    @Test
    @DisplayName("본인이 자기 리뷰에 좋아요를 누르면 알림을 생성하지 않는다.")
    void handleReviewLikedSkipSelfLike() {
        //리뷰 작성자 ID와 좋아요를 누른 ID가 같다
        ReviewLikedEvent event = new ReviewLikedEvent(REVIEW_ID, AUTHOR_ID, AUTHOR_ID, NICKNAME);
        listener.handleReviewLiked(event);

        then(notificationService).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("다른 사람이 좋아요를 누르면 알림을 생성한다.")
    void handleReviewLikedCreatesNotification() {
        ReviewLikedEvent event = new ReviewLikedEvent(REVIEW_ID, AUTHOR_ID, OTHER_ID, NICKNAME);
        listener.handleReviewLiked(event);

        then(notificationService).should().notifyLike(event);
    }

    @Test
    @DisplayName("좋아요 알림 생성에 실패해도 예외를 던지지 않는다.")
    void handleReviewLikedSwallowsFailure() {
        ReviewLikedEvent event = new ReviewLikedEvent(REVIEW_ID, AUTHOR_ID, OTHER_ID, NICKNAME);
        willThrow(new IllegalStateException("DB 오류")).given(notificationService).notifyLike(event);
        // 알림은 부가 기능이라, 실패가 좋아요 요청 자체를 실패시키면 안 된다
        assertThatCode(() ->
                listener.handleReviewLiked(event)).doesNotThrowAnyException();
    }

    // ───────── 댓글 ─────────

    @Test
    @DisplayName("다른 사람이 댓글을 남기면 댓글 알림을 만든다")
    void handleCommentCreatedCreatesNotification() {
        CommentCreatedEvent event = new CommentCreatedEvent(REVIEW_ID, AUTHOR_ID, OTHER_ID, NICKNAME);

        listener.handleCommentCreated(event);

        then(notificationService).should().notifyComment(event);
    }

    @Test
    @DisplayName("본인이 자기 리뷰에 댓글을 남기면 알림을 만들지 않는다")
    void handleCommentCreatedSkipsSelfComment() {
        CommentCreatedEvent event = new CommentCreatedEvent(REVIEW_ID, AUTHOR_ID, AUTHOR_ID, NICKNAME);

        listener.handleCommentCreated(event);

        then(notificationService).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("댓글 알림 생성이 실패해도 예외를 던지지 않는다")
    void handleCommentCreatedSwallowsFailure() {
        CommentCreatedEvent event = new CommentCreatedEvent(REVIEW_ID, AUTHOR_ID, OTHER_ID, NICKNAME);
        willThrow(new IllegalStateException("DB 오류")).given(notificationService).notifyComment(event);

        assertThatCode(() -> listener.handleCommentCreated(event)).doesNotThrowAnyException();
    }

    // ───────── 인기 리뷰 선정 ─────────

    @Test
    @DisplayName("인기 리뷰로 선정되면 순위 알림을 만든다")
    void handlePopularReviewRankedCreatesNotification() {
        // 선정은 작성자 본인의 일이 아니라 시스템이 정한 결과라서, 본인 여부를 따지지 않는다
        PopularReviewRankedEvent event = new PopularReviewRankedEvent(REVIEW_ID, AUTHOR_ID, Period.DAILY, RANK);

        listener.handlePopularReviewRanked(event);

        then(notificationService).should().notifyRank(event);
    }

    @Test
    @DisplayName("순위 알림 생성이 실패해도 예외를 던지지 않는다")
    void handlePopularReviewRankedSwallowsFailure() {
        PopularReviewRankedEvent event = new PopularReviewRankedEvent(REVIEW_ID, AUTHOR_ID, Period.DAILY, RANK);
        willThrow(new IllegalStateException("DB 오류")).given(notificationService).notifyRank(event);

        assertThatCode(() -> listener.handlePopularReviewRanked(event)).doesNotThrowAnyException();
    }
}
