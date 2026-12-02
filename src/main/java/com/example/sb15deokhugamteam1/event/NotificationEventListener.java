package com.example.sb15deokhugamteam1.event;

import com.example.sb15deokhugamteam1.service.NotificationService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 다른 파트(리뷰·댓글·대시보드)가 발행한 이벤트를 받아 알림을 만든다.
 *
 *   AFTER_COMMIT: 이벤트를 발행한 쪽의 저장이 커밋된 뒤에만 실행한다.
 *       저장이 롤백되면 알림도 만들지 않는다.
 *   fallbackExecution: 배치처럼 트랜잭션 밖에서 발행해도 이벤트가 버려지지 않고 실행한다.
 *   예외 처리: 알림은 부가 기능이다. AFTER_COMMIT 단계의 예외는 발행한 쪽(좋아요·댓글 요청)까지 전달되어
 *       이미 저장된 요청이 실패한 것처럼 보이므로, 여기서 잡아 로그만 남긴다.
 *   새 트랜잭션: 알림 저장은 NotificationService의 REQUIRES_NEW 트랜잭션에서 이루어진다.
 *
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationEventListener {

    // 실패 로그에 어떤 알림이었는지 남기기 위한 이름
    private static final String LIKE_TYPE = "좋아요";
    private static final String COMMENT_TYPE = "댓글";
    private static final String RANK_TYPE = "인기 리뷰";

    private final NotificationService notificationService;
    // 이벤트 값 검사기. 이벤트 클래스에 붙인 @NotNull, @NotBlank를 실제로 검사한다
    private final Validator validator;

    // 리뷰에 좋아요가 눌렸을 때. 작성자 본인이 누른 경우는 알림을 만들지 않는다.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleReviewLiked(ReviewLikedEvent event) {
        if (!isValid(event)) {
            return;
        }
        // 본인 알림이 생길 때 원인을 구분하기 위한 로그(리스너를 거쳤는지, 두 id가 무엇인지)
        log.debug("좋아요 이벤트 수신: reviewId={}, authorId={}, likerId={}",
                event.reviewId(), event.reviewAuthorId(), event.likerId());
        if (isSelf(event.likerId(), event.reviewAuthorId())) {
            log.debug("본인 리뷰에 누른 좋아요라 알림을 만들지 않음: reviewId={}", event.reviewId());
            return;
        }
        notifySafely(LIKE_TYPE, event.reviewId(), event.reviewAuthorId(), () -> notificationService.notifyLike(event));
    }

    // 리뷰에 댓글이 달렸을 때. 작성자 본인이 쓴 경우는 알림을 만들지 않는다.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleCommentCreated(CommentCreatedEvent event) {
        if (!isValid(event)) {
            return;
        }
        if (isSelf(event.commenterId(), event.reviewAuthorId())) {
            log.debug("본인 리뷰에 쓴 댓글이라 알림을 만들지 않음: reviewId={}", event.reviewId());
            return;
        }
        notifySafely(COMMENT_TYPE, event.reviewId(), event.reviewAuthorId(),
                () -> notificationService.notifyComment(event));
    }

    // 리뷰가 인기 리뷰로 선정됐을 때. 시스템이 정한 결과라서 본인 여부를 따지지 않는다.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handlePopularReviewRanked(PopularReviewRankedEvent event) {
        if (!isValid(event)) {
            return;
        }
        notifySafely(RANK_TYPE, event.reviewId(), event.reviewAuthorId(),
                () -> notificationService.notifyRank(event));
    }

    // 행동한 사람과 리뷰 작성자가 같은 사람인지 확인한다(둘 중 하나가 null이어도 오류 없이 비교)
    private boolean isSelf(UUID actorId, UUID reviewAuthorId) {
        return Objects.equals(actorId, reviewAuthorId);
    }

    // 이벤트에 빠진 값이 없는지 검사한다. 값이 비어 있으면 알림을 만들지 않고 에러 로그만 남긴다.
    // 예외를 던지지 않는 이유: 알림 때문에 좋아요·댓글 요청이 실패하면 안 되기 때문이다(위 예외 처리와 같은 기준).
    private boolean isValid(Object event) {
        Set<ConstraintViolation<Object>> violations = validator.validate(event);
        if (violations.isEmpty()) {
            return true;
        }
        // 어떤 값이 문제인지 알 수 있게 필드 이름과 사유를 함께 남긴다. 예: likerId must not be null
        String reasons = violations.stream()
                .map(v -> v.getPropertyPath() + " " + v.getMessage())
                .sorted()
                .collect(Collectors.joining(", "));
        log.error("알림 이벤트 값이 올바르지 않아 알림을 만들지 않음: event={}, reasons={}", event, reasons);
        return false;
    }

    // 알림 생성을 실행하되, 실패하면 예외를 던지지 않고 로그만 남긴다.
    private void notifySafely(String type, UUID reviewId, UUID receiverId, Runnable notification) {
        try {
            notification.run();
        } catch (RuntimeException e) {
            log.error("{} 알림 생성 실패: reviewId={}, receiverId={}", type, reviewId, receiverId, e);
        }
    }
}
