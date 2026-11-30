package com.example.sb15deokhugamteam1.scheduler;

import com.example.sb15deokhugamteam1.service.NotificationService;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 오래된 알림을 매일 정리하는 스케줄러. 확인한 지 1주일이 지난 알림을 지운다.
 * 삭제 기준(1주일)과 실제 삭제는 NotificationService가 맡고, 여기서는 "언제 실행할지"만 정한다.
 * 서버가 여러 대여서 같은 시각에 두 번 실행돼도, 이미 지워진 알림은 삭제 대상이 아니라서 결과는 같다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationCleanupScheduler {

    // 매일 새벽 3시(한국 시간). 크론 형식은 "초 분 시 일 월 요일"이다
    private static final String CLEANUP_CRON = "0 0 3 * * *";
    private static final String CLEANUP_ZONE = "Asia/Seoul";

    private final NotificationService notificationService;

    // 오래된 알림을 지운다. 실패해도 다음 날 다시 실행되도록 예외는 로그만 남기고 밖으로 던지지 않는다.
    @Scheduled(cron = CLEANUP_CRON, zone = CLEANUP_ZONE)
    public void cleanUp() {
        try {
            notificationService.deleteExpiredConfirmed(Instant.now());
        }catch (RuntimeException e) {
            log.error("오래된 알림 정리 실패", e);
        }
    }
}
