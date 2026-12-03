package com.example.sb15deokhugamteam1.service.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import com.example.sb15deokhugamteam1.service.LogUploadService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.annotation.Scheduled;

// 스케줄러가 "어제" 날짜로 업로드를 요청하는지, 실패해도 예외를 던지지 않는지, 실행 시각 설정이 의도와 같은지 확인한다.
// 실제로 새벽 1시까지 기다리지 않도록 시계(Clock)를 고정해서 쓰고, 실행 시각은 설정(@Scheduled)을 읽어서 확인한다.
@ExtendWith(MockitoExtension.class)
public class LogUploadSchedulerTest {

    // 2026-11-20 01:00(서울)에 실행되는 상황. 이때 "어제"는 2026-11-19이다
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-19T16:00:00Z"),
            ZoneId.of("Asia/Seoul"));
    private static final LocalDate YESTERDAY = LocalDate.of(2026, 11, 19);

    @Mock
    LogUploadService logUploadService;

    LogUploadScheduler scheduler;

    @BeforeEach
    void setUp() {
        scheduler = new LogUploadScheduler(logUploadService, CLOCK);
    }

    @Test
    @DisplayName("실행하면 어제 날짜의 로그 파일 업로드를 요청한다.")
    void requestsUploadOfYesterdaysLog() {
        scheduler.uploadYesterdayLog();

        then(logUploadService).should().uploadLogOf(YESTERDAY);
    }

    @Test
    @DisplayName("업로드에 실패해도 예외를 던지지 않는다.")
    void swallowFailure() {
        given(logUploadService.uploadLogOf(any(LocalDate.class))).willThrow(new IllegalStateException("S3 오류"));

        // 한 번 실패해도 다음 날 다시 실행되어야 하므로, 예외로 스케줄러가 멈추면 안 된다
        assertThatCode(() -> scheduler.uploadYesterdayLog()).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("매일 새벽 1시에, 서버 기본 시간대(로그 파일이 넘어가는 시간대와 같은 기준)로 실행되도록 설정돼 있다.")
    void runsEveryDayAtOneAmInServerTimeZone() throws NoSuchMethodException {
        Scheduled scheduled =
                LogUploadScheduler.class.getMethod("uploadYesterdayLog").getAnnotation(Scheduled.class);

        // 크론 형식: 초 분 시 일 월 요일 → 매일 01시 00분 00초
        assertThat(scheduled.cron()).isEqualTo("0 0 1 * * *");
        // 시간대를 지정하지 않으면 서버(JVM) 기본 시간대를 쓴다. 로그 파일이 날짜별로 넘어가는 기준도 같은 시간대다
        assertThat(scheduled.zone()).isEmpty();
    }
}
