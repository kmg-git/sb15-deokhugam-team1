package com.example.sb15deokhugamteam1.config;


import com.example.sb15deokhugamteam1.entity.Period;
import com.example.sb15deokhugamteam1.service.DashboardAggregationService;
import java.time.LocalDate;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class DashboardBatchConfig {

    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    private final DashboardAggregationService aggregationService;

    @Bean
    public Job dashboardRankingJob(JobRepository jobRepository, Step dashboardAggregationStep) {
        return new JobBuilder("dashboardRankingJob", jobRepository).start(dashboardAggregationStep)
                .build();
    }

    @Bean
    public Step dashboardAggregationStep(JobRepository jobRepository,
            Tasklet dashboardAggregationTasklet, PlatformTransactionManager transactionManager) {
        return new StepBuilder("dashboardAggregationStep", jobRepository).tasklet(
                dashboardAggregationTasklet, transactionManager).build();
    }

    @Bean
    public Tasklet dashboardAggregationTasklet() {
        return (contribution, chunkContext) -> {
            Object rawBaseDate = chunkContext.getStepContext().getJobParameters().get("baseDate");
            LocalDate baseDate =
                    (rawBaseDate != null && !rawBaseDate.toString().isBlank()) ? LocalDate.parse(
                            rawBaseDate.toString()) : LocalDate.now(ZONE);

            // JobParameters에서 period 값을 꺼내 개별 실행과 전체 순회 실행을 모두 지원하도록 분기 추가
            Object rawPeriod = chunkContext.getStepContext().getJobParameters().get("period");

            if (rawPeriod != null && !rawPeriod.toString().isBlank()) {
                // 스케줄러 등에서 특정 period만 넘긴 경우 해당 기간만 집계
                Period period = Period.valueOf(rawPeriod.toString());
                aggregationService.aggregateAll(period, baseDate);
            } else {
                for (Period period : Period.values()) {
                    aggregationService.aggregateAll(period, baseDate);
                }
            }
            return RepeatStatus.FINISHED;
        };
    }
}