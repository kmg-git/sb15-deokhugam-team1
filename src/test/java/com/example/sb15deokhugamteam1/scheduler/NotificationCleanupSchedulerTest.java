package com.example.sb15deokhugamteam1.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import com.example.sb15deokhugamteam1.service.NotificationService;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.annotation.Scheduled;

// 스케줄러가 정리 서비스를 호출하는지, 실패해도 예외를 던지지 않는지, 실행 시각 설정이 의도와 같은지 확인한다.
// 실제로 새벽 3시가 될 때까지 기다리지 않고, 메서드를 직접 호출하거나 설정(@Scheduled)을 읽어서 확인한다.
@ExtendWith(MockitoExtension.class)
public class NotificationCleanupSchedulerTest {

    @Mock
    NotificationService notificationService;

    @InjectMocks
    NotificationCleanupScheduler scheduler;

    @Test
    @DisplayName("실행하면 현재 시각을 넘겨 오래된 알림 정리를 요청한다.")
    void cleanUpRequestDeletionWithCurrentTime() {
        given(notificationService.deleteExpiredConfirmed(any(Instant.class))).willReturn(2);
        Instant before = Instant.now();

        scheduler.cleanUp();

        Instant after = Instant.now();
        ArgumentCaptor<Instant> captor = ArgumentCaptor.forClass(Instant.class);
        then(notificationService).should().deleteExpiredConfirmed(captor.capture());
        // 서비스에 넘긴 시각이 "실행하던 때의 현재 시각"인지 확인한다
        assertThat(captor.getValue()).isBetween(before, after);
    }

    @Test
    @DisplayName("정리에 실패해도 예외를 던지지 않는다.")
    void cleanUpSwallowsFailure() {
        given(notificationService.deleteExpiredConfirmed(any(Instant.class))).willThrow(new IllegalStateException("DB 오류"));

        // 한 번 실패해도 다음 날 다시 실행되어야 하므로, 예외로 스케줄러가 멈추면 안 된다
        assertThatCode(() -> scheduler.cleanUp()).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("매일 새벽 3시(한국 시간)에 실행되도록 설정돼 있다")
    void runsEveryDayAtThreeAmInSeoul() throws NoSuchMethodException {
        Scheduled scheduled = NotificationCleanupScheduler.class.getMethod("cleanUp").getAnnotation(Scheduled.class);

        // 크론 형식: 초 분 시 일 월 요일 → 매일 03시 00분 00초
        assertThat(scheduled.cron()).isEqualTo("0 0 3 * * *");
        assertThat(scheduled.zone()).isEqualTo("Asia/Seoul");
    }
}
