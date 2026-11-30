package com.example.sb15deokhugamteam1.service;

import com.example.sb15deokhugamteam1.entity.Notification;
import com.example.sb15deokhugamteam1.entity.Period;
import com.example.sb15deokhugamteam1.entity.Review;
import com.example.sb15deokhugamteam1.entity.User;
import com.example.sb15deokhugamteam1.event.CommentCreatedEvent;
import com.example.sb15deokhugamteam1.event.PopularReviewRankedEvent;
import com.example.sb15deokhugamteam1.event.ReviewLikedEvent;
import com.example.sb15deokhugamteam1.repository.NotificationRepository;
import com.example.sb15deokhugamteam1.repository.ReviewRepository;
import com.example.sb15deokhugamteam1.repository.UserRepository;

import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private static final String LIKE_MESSAGE = "%s님이 나의 리뷰를 좋아합니다.";
    private static final String COMMENT_MESSAGE = "%s님이 나의 리뷰에 댓글을 남겼습니다.";
    private static final String POPULAR_RANK_MESSAGE = "나의 리뷰가 %s 인기 리뷰 %d위에 선정되었습니다.";

    private static final String DAILY_NAME = "일간";
    private static final String WEEKLY_NAME = "주간";
    private static final String MONTHLY_NAME = "월간";
    private static final String ALL_TIME_NAME = "역대";

    // 확인한 알림을 보관하는 기간. 이 기간이 지난 알림은 정리 스케줄러가 지운다
    private static final Duration CONFIRMED_RETENTION = Duration.ofDays(7);

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final ReviewRepository reviewRepository;

    @Transactional
    public void notifyLike(ReviewLikedEvent event) {
        String message = LIKE_MESSAGE.formatted(event.likerNickname());
        save(event.reviewAuthorId(), event.reviewId(), message);
    }

    @Transactional
    public void notifyComment(CommentCreatedEvent event) {
        String message = COMMENT_MESSAGE.formatted(event.commenterNickname());
        save(event.reviewAuthorId(), event.reviewId(), message);
    }

    @Transactional
    public void notifyRank(PopularReviewRankedEvent event) {
        String message = POPULAR_RANK_MESSAGE.formatted(periodName(event.period()), event.rank());
        save(event.reviewAuthorId(), event.reviewId(), message);
    }

    private void save(UUID receiverId, UUID reviewId, String message) {
        User receiver = userRepository.getReferenceById(receiverId);
        Review review = reviewRepository.getReferenceById(reviewId);
        notificationRepository.save(Notification.create(receiver, review, message));
        log.info("알림 생성: userId={}, reviewId={}", receiverId, reviewId);
    }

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
