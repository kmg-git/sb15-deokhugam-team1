package com.example.sb15deokhugamteam1.service.scheduler;

import com.example.sb15deokhugamteam1.entity.Period;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobExecutionAlreadyRunningException;
import org.springframework.batch.core.launch.JobInstanceAlreadyCompleteException;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class DashboardBatchScheduler {

    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    // Spring Batch 6.x 권장: JobLauncher 대신 JobOperator 주입
    private final JobOperator jobOperator;
    private final Job dashboardRankingJob;
    private final DashboardBatchLock batchLock;

    @Scheduled(cron = "0 0 0 * * *", zone = "Asia/Seoul")
    public void runDailyAggregation() {
        runAggregation(LocalDate.now(ZONE), false);
    }

    public void runAggregation(LocalDate baseDate) {
        runAggregation(baseDate, false);
    }

    public void runAggregation(LocalDate baseDate, boolean forceRestart) {
        if (!batchLock.tryRun(() -> aggregatePeriods(baseDate, forceRestart))) {
            log.info("대시보드 집계 건너뜀 baseDate={}, reason=다른 서버에서 실행 중", baseDate);
        }
    }

    private void aggregatePeriods(LocalDate baseDate, boolean forceRestart) {
        log.info("대시보드 집계 시작 baseDate={}, forceRestart={}", baseDate, forceRestart);

        for (Period period : Period.values()) {
            long startMillis = System.currentTimeMillis();
            try {
                JobParametersBuilder builder = new JobParametersBuilder()
                        .addString("baseDate", baseDate.toString(), true)
                        .addString("period", period.name(), true);

                if (forceRestart) {
                    builder.addString("runNonce", UUID.randomUUID().toString(), true);
                }

                JobParameters jobParameters = builder.toJobParameters();
                JobExecution execution = jobOperator.start(dashboardRankingJob, jobParameters);

                // Job이 실패해도 예외가 아니라 FAILED 상태로 돌아온다
                if (execution.getStatus() != BatchStatus.COMPLETED) {
                    log.error("대시보드 집계 실패 period={}, baseDate={}, status={}, exit={}",
                            period, baseDate, execution.getStatus(),
                            execution.getExitStatus().getExitDescription());
                    continue;
                }

                log.info("대시보드 집계 완료 period={}, baseDate={}, elapsed={}ms",
                        period, baseDate, System.currentTimeMillis() - startMillis);
            } catch (JobInstanceAlreadyCompleteException
                     | JobExecutionAlreadyRunningException e) {
                // 이미 끝났거나 실행 중으로 기록된 기준일
                log.info("대시보드 집계 건너뜀 period={}, baseDate={}, reason={}",
                        period, baseDate, e.getMessage());
            } catch (Exception e) {
                log.error("대시보드 집계 실패 period={}, baseDate={}", period, baseDate, e);
            }
        }

        log.info("대시보드 집계 종료 baseDate={}", baseDate);
    }
}
