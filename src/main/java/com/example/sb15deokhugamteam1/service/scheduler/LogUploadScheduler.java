package com.example.sb15deokhugamteam1.service.scheduler;

import com.example.sb15deokhugamteam1.service.LogUploadService;
import java.time.Clock;
import java.time.LocalDate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 어제 로그 파일을 매일 S3에 올리는 스케줄러.
 * 올릴 파일과 위치는 LogUploadService가 정하고, 여기서는 "언제, 어느 날짜로 실행할지"만 정한다.
 */
@Slf4j
@Component
public class LogUploadScheduler {

    // 매일 새벽 1시. 크론 형식은 "초 분 시 일 월 요일"이다.
    // 시간대(zone)를 일부러 지정하지 않는다. 로그 파일이 날짜별로 넘어가는 시각은 서버(JVM) 기본 시간대로 정해지므로,
    // 여기서도 같은 기본 시간대를 써야 "어제"가 서로 어긋나지 않는다(컨테이너는 보통 UTC)
    static final String UPLOAD_CRON = "0 0 1 * * *";

    private final LogUploadService logUploadService;

    // 현재 날짜를 구하는 시계. 테스트에서는 고정된 시계를 넣어, 실행하는 날과 상관없이 "어제"를 확인한다
    private final Clock clock;

    // 스프링이 쓰는 생성자. 서버 기본 시간대의 시스템 시계를 쓴다
    @Autowired
    public LogUploadScheduler(LogUploadService logUploadService) {
        this(logUploadService, Clock.systemDefaultZone());
    }

    // 테스트용 생성자
    public LogUploadScheduler(LogUploadService logUploadService, Clock clock) {
        this.logUploadService = logUploadService;
        this.clock = clock;
    }

    // 어제 로그 파일을 올린다. 실패해도 다음 날 다시 실행되도록 예외는 로그만 남기고 밖으로 던지지 않는다
    @Scheduled(cron = UPLOAD_CRON)
    public void uploadYesterdayLog() {
        LocalDate yesterday = LocalDate.now(clock).minusDays(1);
        // logback은 날짜가 바뀐 뒤 "처음 로그가 찍힐 때" 어제 파일로 넘긴다. 이 시각에 다른 로그가 없을 수도 있어서,
        // 파일을 찾기 전에 로그를 한 줄 남겨 파일이 확실히 넘어가게 한다
        log.info("어제 로그 파일 업로드 시작: date={}", yesterday);
        try {
            logUploadService.uploadLogOf(yesterday);
        }catch (RuntimeException e) {
            log.error("로그 파일 업로드 실패: date={}", yesterday, e);
        }
    }
}
