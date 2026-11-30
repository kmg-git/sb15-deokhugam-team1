package com.example.sb15deokhugamteam1.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.example.sb15deokhugamteam1.repository.NotificationRepository;
import com.example.sb15deokhugamteam1.repository.ReviewRepository;
import com.example.sb15deokhugamteam1.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import static org.mockito.BDDMockito.then;
import java.util.UUID;

// 알림을 지우는 서비스 메서드 두 가지를 확인한다.
//  - deleteExpiredConfirmed: 오래된 알림 정리(스케줄러가 호출)
//  - deleteAllByUserId: 사용자 완전 삭제 때 그 사용자의 알림 삭제(사용자 파트가 호출)
// 알림 생성은 NotificationServiceTest, 목록·확인 API는 NotificationServiceApiTest에 있다.
// 실제 삭제 쿼리는 NotificationRepositoryCleanupTest에서 확인한다.
@ExtendWith(MockitoExtension.class)
public class NotificationServiceCleanupTest {

    private static final Instant NOW = Instant.parse("2026-11-26T03:00:00Z");
    private static final Duration RETENTION = Duration.ofDays(7);

    @Mock
    NotificationRepository notificationRepository;

    @Mock
    UserRepository userRepository;

    @Mock
    ReviewRepository reviewRepository;

    @InjectMocks
    NotificationService notificationService;

    @Test
    @DisplayName("현재 시각보다 1주일 전을 기준으로 삭제하고, 지운 개수를 돌려준다.")
    void deletesConfirmedNotificationOlderThanOneWeek() {
        // 기준 시각(현재 - 7일)으로 호출될 때만 3을 돌려주도록 정해, 기준 시각 계산이 맞는지 함께 확인한다
        Instant threshold = NOW.minus(RETENTION);
        given(notificationRepository.deleteConfirmedBefore(threshold)).willReturn(3);

        int deleted = notificationService.deleteExpiredConfirmed(NOW);

        assertThat(deleted).isEqualTo(3);
    }

    @Test
    @DisplayName("사용자의 알림을 모두 지우도록 요청하며, 사용자가 존재하는지는 확인하지 않는다.")
    void deletesAllNotificationsOfUser() {
        UUID userId = UUID.randomUUID();
        given(notificationRepository.deleteByUserId(userId)).willReturn(4);

        notificationService.deleteAllByUserId(userId);

        then(notificationRepository).should().deleteByUserId(userId);
        // 이미 탈퇴(논리 삭제)한 사용자의 알림도 지워야 하므로, 사용자 조회를 하지 않는다
        then(userRepository).shouldHaveNoInteractions();
    }
}
