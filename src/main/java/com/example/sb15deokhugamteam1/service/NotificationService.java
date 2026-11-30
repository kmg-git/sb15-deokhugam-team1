package com.example.sb15deokhugamteam1.service;

import com.example.sb15deokhugamteam1.dto.page.CursorPageResponseNotificationDto;
import com.example.sb15deokhugamteam1.dto.request.NotificationUpdateRequest;
import com.example.sb15deokhugamteam1.dto.response.NotificationDto;
import com.example.sb15deokhugamteam1.entity.Notification;
import com.example.sb15deokhugamteam1.entity.Period;
import com.example.sb15deokhugamteam1.entity.Review;
import com.example.sb15deokhugamteam1.entity.User;
import com.example.sb15deokhugamteam1.event.CommentCreatedEvent;
import com.example.sb15deokhugamteam1.event.PopularReviewRankedEvent;
import com.example.sb15deokhugamteam1.event.ReviewLikedEvent;
import com.example.sb15deokhugamteam1.exception.notification.NotificationForbiddenException;
import com.example.sb15deokhugamteam1.exception.notification.NotificationInvalidCursorException;
import com.example.sb15deokhugamteam1.exception.notification.NotificationNotFoundException;
import com.example.sb15deokhugamteam1.exception.user.UserNotFoundException;
import com.example.sb15deokhugamteam1.mapper.dto.NotificationMapper;
import com.example.sb15deokhugamteam1.repository.NotificationRepository;
import com.example.sb15deokhugamteam1.repository.ReviewRepository;
import com.example.sb15deokhugamteam1.repository.UserRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import org.springframework.transaction.annotation.Propagation;

/**
 * 알림 서비스.
 * <ul>
 *   <li>알림 생성(notify*): 리뷰·댓글·대시보드 파트가 발행한 이벤트를 받아 알림을 저장한다.</li>
 *   <li>알림 API(findAll, updateConfirmed, markAllAsRead): 알림 컨트롤러가 호출한다.</li>
 * </ul>
 * 다른 파트의 서비스를 직접 부르지 않고, 이벤트로만 연결된다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    // 알림 문구. %s에는 닉네임 또는 기간 이름, %d에는 순위가 들어간다
    // TODO(이름): 알림 문구는 요구사항 문서의 예시가 있으면 그에 맞춰 수정
    private static final String LIKE_MESSAGE = "%s님이 나의 리뷰를 좋아합니다.";
    private static final String COMMENT_MESSAGE = "%s님이 나의 리뷰에 댓글을 남겼습니다.";
    private static final String POPULAR_RANK_MESSAGE = "나의 리뷰가 %s 인기 리뷰 %d위에 선정되었습니다.";

    // 인기 리뷰 알림 문구에 들어가는 기간 이름
    private static final String DAILY_NAME = "일간";
    private static final String WEEKLY_NAME = "주간";
    private static final String MONTHLY_NAME = "월간";
    private static final String ALL_TIME_NAME = "역대";

    // 확인한 알림을 보관하는 기간. 이 기간이 지난 알림은 정리 스케줄러가 지운다
    private static final Duration CONFIRMED_RETENTION = Duration.ofDays(7);

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final ReviewRepository reviewRepository;

    // ───────── 알림 생성: 이벤트 리스너가 호출한다 ─────────
    // 리스너는 좋아요·댓글 저장이 커밋된 직후에 호출된다. 이때 기존 트랜잭션에 참여(REQUIRED)하면
    // 이미 끝난 트랜잭션에 묶여 알림이 저장되지 않으므로, 알림 생성은 항상 새 트랜잭션(REQUIRES_NEW)에서 처리한다.
    /**
     * 리뷰에 좋아요가 눌렸을 때, 리뷰 작성자에게 보낼 알림을 만든다
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void notifyLike(ReviewLikedEvent event) {
        String message = LIKE_MESSAGE.formatted(event.likerNickname());
        save(event.reviewAuthorId(), event.reviewId(), message);
    }

    /**
     * 리뷰에 댓글이 달렸을 때, 리뷰 작성자에게 보낼 알림을 만든다
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void notifyComment(CommentCreatedEvent event) {
        String message = COMMENT_MESSAGE.formatted(event.commenterNickname());
        save(event.reviewAuthorId(), event.reviewId(), message);
    }

    /**
     * 리뷰가 인기 리뷰 순위(10위 안)에 들었을 때, 리뷰 작성자에게 보낼 알림을 만든다
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void notifyRank(PopularReviewRankedEvent event) {
        String message = POPULAR_RANK_MESSAGE.formatted(periodName(event.period()), event.rank());
        save(event.reviewAuthorId(), event.reviewId(), message);
    }

    // ───────── 알림 API: 컨트롤러가 호출한다 ─────────

    /**
     * 알림 목록을 커서 방식으로 조회한다.
     * 정렬 기준은 (생성 시각, id) 두 가지이고, cursor는 마지막 알림의 id, after는 마지막 알림의 생성 시각이다.
     * 같은 시각에 만들어진 알림이 있어도 id로 순서가 정해지므로, 다음 페이지에서 빠지거나 겹치지 않는다.
     */
    @Transactional(readOnly = true)
    public CursorPageResponseNotificationDto findAll(UUID userId, Sort.Direction direction,
                                                     String cursor, Instant after, int limit) {
        validateUserExists(userId);
        UUID cursorId = parseCursor(cursor, after);

        // limit보다 1개 더 조회한다. 1개가 남으면 다음 페이지가 있다는 뜻이고, 그 1개는 응답에서 뺀다
        List<NotificationDto> rows = notificationRepository.findPage(userId, direction, cursorId, after, limit);
        boolean hasNext = rows.size() > limit;
        List<NotificationDto> page = hasNext ? rows.subList(0, limit) : rows;

        // 다음 요청에 쓸 커서는 이번 페이지의 마지막 알림 기준이다. 마지막 페이지면 null
        NotificationDto last = hasNext ? page.get(page.size() - 1) : null;
        String nextCursor = hasNext ? last.id().toString() : null;
        Instant nextAfter = hasNext ? last.createdAt() : null;

        return new CursorPageResponseNotificationDto(
                page,
                nextCursor,
                nextAfter,
                page.size(),
                // 전체 개수는 커서와 상관없이 이 사용자의 알림 전체 수다
                notificationRepository.countByUserId(userId),
                hasNext
        );
    }

    // 알림 하나의 확인 상태를 바꾼다. 탈퇴한 사용자면 404, 알림이 없으면 404, 본인의 알림이 아니면 403
    @Transactional
    public NotificationDto updateConfirmed(UUID notificationId, UUID userId, NotificationUpdateRequest request) {
        // 탈퇴한 사용자는 알림을 바꿀 수 없다. 다른 알림 API(findAll, markAllAsRead)와 같은 기준이다
        validateUserExists(userId);
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new NotificationNotFoundException(notificationId));
        // 요청한 사용자(헤더의 사용자 id)와 알림 주인이 다르면 막는다
        if (!notification.getUser().getId().equals(userId)) {
            throw new NotificationForbiddenException(notificationId, userId);
        }

        notification.updateConfirmed(request.confirmed());
        // updatedAt은 flush 때 채워지므로, 응답에 최신 값이 담기도록 먼저 반영한다
        notificationRepository.flush();
        return NotificationMapper.toDto(notification);
    }

    //사용자의 안 읽은 알림을 한 번에 확인 처리한다. 알림을 하나씩 바꾸지 않고 UPDATE 한 번으로 처리한다
    @Transactional
    public void markAllAsRead(UUID userId) {
        validateUserExists(userId);
        int updated = notificationRepository.markAllAsRead(userId, Instant.now());
        log.info("알림 전체 확인: userId={}, count={}", userId, updated);
    }

    // ───────── 내부 메서드 ─────────

    /**
     * 탈퇴하지 않은 사용자인지 확인한다. 없으면 404
     */
    private void validateUserExists(UUID userId) {
        if (userRepository.findByIdAndDeletedAtIsNull(userId).isEmpty()) {
            throw new UserNotFoundException(userId);
        }
    }

    /**
     * cursor 문자열을 알림 id(UUID)로 바꾼다.
     * cursor와 after는 둘 다 있거나 둘 다 없어야 한다(첫 페이지는 둘 다 없음). 어긋나면 400
     */
    private UUID parseCursor(String cursor, Instant after) {
        if (cursor == null && after == null) {
            return null;
        }
        if (cursor == null || after == null) {
            throw new NotificationInvalidCursorException(cursor, after);
        }
        try {
            return UUID.fromString(cursor);
        } catch (IllegalArgumentException e) {
            // UUID 형식이 아닌 문자열이 온 경우
            throw new NotificationInvalidCursorException(cursor, after);
        }
    }

    /**
     * 알림을 저장한다. 사용자·리뷰는 조회하지 않고 id만 가진 참조(getReferenceById)로 연결한다
     */
    private void save(UUID receiverId, UUID reviewId, String message) {
        User receiver = userRepository.getReferenceById(receiverId);
        Review review = reviewRepository.getReferenceById(reviewId);
        notificationRepository.save(Notification.create(receiver, review, message));
        log.info("알림 생성: userId={}, reviewId={}", receiverId, reviewId);
    }

    /**
     * 이벤트의 기간(Period)을 알림 문구용 한글 이름으로 바꾼다
     */
    private String periodName(Period period) {
        return switch (period) {
            case DAILY -> DAILY_NAME;
            case WEEKLY -> WEEKLY_NAME;
            case MONTHLY -> MONTHLY_NAME;
            case ALL_TIME -> ALL_TIME_NAME;
        };
    }

    // ───────── 알림 정리: 스케줄러가 호출한다 ─────────

    /**
     * 확인한 지 1주일이 지난 알림을 지우고, 지운 개수를 돌려준다.
     * 현재 시각(now)을 직접 구하지 않고 받는 이유: 테스트에서 시각을 고정해 기준 계산을 확인하기 위해서다.
     */
    @Transactional
    public int deleteExpiredConfirmed(Instant now) {
        Instant threshold = now.minus(CONFIRMED_RETENTION);
        int deleted = notificationRepository.deleteConfirmedBefore(threshold);
        log.info("확인 후 {}일이 지난 알림 삭제: count={}", CONFIRMED_RETENTION.toDays(), deleted);
        return deleted;
    }

    // ───────── 사용자 알림 삭제: 사용자 파트가 호출한다 ─────────

    /**
     * 사용자가 받은 알림을 모두 지운다. 사용자를 완전히 삭제하기 전에 사용자 파트가 부른다
     * (알림 → 좋아요 → 댓글 → 리뷰 → 사용자 순서로 자식부터 지워야 오류가 나지 않는다).
     * 사용자 삭제와 함께 성공하거나 실패해야 하므로 새 트랜잭션을 열지 않고, 호출한 쪽의 트랜잭션에 참여한다.
     * 이미 탈퇴(논리 삭제)한 사용자의 알림도 지워야 해서, 사용자가 존재하는지는 확인하지 않는다.
     */
    @Transactional
    public void deleteAllByUserId(UUID userId) {
        int deleted = notificationRepository.deleteByUserId(userId);
        log.info("사용자 알림 전체 삭제: userId={}, count={}", userId, deleted);
    }

}
