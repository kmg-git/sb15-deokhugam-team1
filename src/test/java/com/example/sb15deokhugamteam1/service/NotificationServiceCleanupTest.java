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

// 오래된 알림 정리 메서드(deleteExpiredConfirmed)를 확인한다. 알림 생성은 NotificationServiceTest,
// 목록·확인 API는 NotificationServiceApiTest에 있다. 실제 삭제 쿼리는 NotificationRepositoryCleanupTest에서 확인한다.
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
}
