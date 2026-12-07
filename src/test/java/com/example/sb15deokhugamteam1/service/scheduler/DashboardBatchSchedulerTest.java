package com.example.sb15deokhugamteam1.service.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.example.sb15deokhugamteam1.entity.Period;
import com.example.sb15deokhugamteam1.repository.DashboardSnapshotDateRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.JobInstance;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.launch.JobInstanceAlreadyCompleteException;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;



@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class DashboardBatchSchedulerTest {

  @Mock
  private JobOperator jobOperator;

  @Mock
  private Job dashboardRankingJob;

  @Mock
  private DashboardBatchLock batchLock;

  @Mock
  private JobRepository jobRepository;

  @Mock
  private DashboardBatchMetrics metrics;

  @Mock
  private DashboardSnapshotDateRepository snapshotDateRepository;

  @InjectMocks
  private DashboardBatchScheduler dashboardBatchScheduler;

  @BeforeEach
  void setUp() {
    lenient().when(batchLock.tryRun(any())).thenAnswer(invocation -> {
      invocation.<Runnable>getArgument(0).run();
      return true;
    });
  }

  @Test
  @DisplayName("기준일로 집계 실행 시 모든 Period에 대해 baseDate와 period 파라미터로 Job을 시작한다")
  void runAggregation_startsJobForEachPeriodWithParameters() throws Exception {
    // given
    LocalDate baseDate = LocalDate.of(2026, 11, 30);
    given(jobOperator.start(eq(dashboardRankingJob), any(JobParameters.class)))
        .willReturn(execution(BatchStatus.COMPLETED));

    // when
    dashboardBatchScheduler.runAggregation(baseDate);

    // then
    verify(jobOperator, times(Period.values().length))
        .start(eq(dashboardRankingJob), argThat((JobParameters params) ->
            params != null && baseDate.toString().equals(params.getString("baseDate"))
        ));

    for (Period period : Period.values()) {
      verify(jobOperator).start(
          eq(dashboardRankingJob),
          argThat((JobParameters params) ->
              params != null
                  && baseDate.toString().equals(params.getString("baseDate"))
                  && period.name().equals(params.getString("period"))
          )
      );
    }
  }

  @Test
  @DisplayName("한 기간이 FAILED로 끝나면 완료가 아닌 실패로 기록하고 나머지 기간을 계속 집계한다")
  void runAggregation_logsFailureAndContinues(CapturedOutput output) throws Exception {
    // given
    given(jobOperator.start(eq(dashboardRankingJob), any(JobParameters.class)))
            .willReturn(
                    execution(BatchStatus.FAILED),
                    execution(BatchStatus.COMPLETED),
                    execution(BatchStatus.COMPLETED),
                    execution(BatchStatus.COMPLETED)
            );
    // when
    dashboardBatchScheduler.runAggregation(LocalDate.of(2026, 11, 30));

    // then
    verify(jobOperator, times(Period.values().length))
        .start(eq(dashboardRankingJob), any(JobParameters.class));
    assertThat(output)
        .contains("대시보드 집계 실패 period=DAILY")
        .doesNotContain("대시보드 집계 완료 period=DAILY")
        .contains("대시보드 집계 완료 period=WEEKLY");
  }

  @Test
  @DisplayName("이미 끝난 기준일이면 실패가 아니라 건너뜀으로 기록한다")
  void runAggregation_skipsCompletedInstance(CapturedOutput output) throws Exception {
    // given
    given(jobOperator.start(eq(dashboardRankingJob), any(JobParameters.class)))
        .willThrow(new JobInstanceAlreadyCompleteException("already complete"));

    // when
    dashboardBatchScheduler.runAggregation(LocalDate.of(2026, 11, 30));

    // then
    assertThat(output)
        .contains("대시보드 집계 건너뜀 period=DAILY")
        .doesNotContain("대시보드 집계 실패");
  }

  @Test
  @DisplayName("다른 서버가 실행 중이면 Job을 시작하지 않고 건너뜀으로 기록한다")
  void runAggregation_skipsWhenLocked(CapturedOutput output) {
    // given
    willReturn(false).given(batchLock).tryRun(any());

    // when
    dashboardBatchScheduler.runAggregation(LocalDate.of(2026, 11, 30));

    // then
    verifyNoInteractions(jobOperator);
    assertThat(output).contains("다른 서버에서 실행 중").doesNotContain("대시보드 집계 실패");
  }

  @Test
  @DisplayName("오늘 집계를 마치지 못한 기간이 있으면 다시 시도한다")
  void runMissedAggregation_retriesWhenMissing() throws Exception {
    LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
    given(snapshotDateRepository.findLatest(any())).willReturn(Optional.of(today.minusDays(1)));
    given(jobOperator.start(eq(dashboardRankingJob), any(JobParameters.class)))
        .willReturn(execution(BatchStatus.COMPLETED));

    dashboardBatchScheduler.runMissedAggregation();

    verify(jobOperator, times(Period.values().length))
        .start(eq(dashboardRankingJob), any(JobParameters.class));
  }

  @Test
  @DisplayName("오늘 집계가 모두 끝났으면 다시 실행하지 않는다")
  void runMissedAggregation_skipsWhenCompleted() {
    LocalDate tomorrow = LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(1);
    given(snapshotDateRepository.findLatest(any())).willReturn(Optional.of(tomorrow));

    dashboardBatchScheduler.runMissedAggregation();

    verifyNoInteractions(batchLock, jobOperator);
  }

  private JobExecution execution(BatchStatus status) {
    JobExecution execution =
        new JobExecution(1L, new JobInstance(1L, "dashboardRankingJob"), new JobParameters());
    execution.setStatus(status);
    return execution;
  }
}
