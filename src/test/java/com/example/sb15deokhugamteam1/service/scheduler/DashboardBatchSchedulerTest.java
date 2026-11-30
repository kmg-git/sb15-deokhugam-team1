package com.example.sb15deokhugamteam1.service.scheduler;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.example.sb15deokhugamteam1.entity.Period;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.launch.JobOperator;



@ExtendWith(MockitoExtension.class)
class DashboardBatchSchedulerTest {

  @Mock
  private JobOperator jobOperator;

  @Mock
  private Job dashboardRankingJob;

  @InjectMocks
  private DashboardBatchScheduler dashboardBatchScheduler;

  @Test
  @DisplayName("기준일로 집계 실행 시 모든 Period에 대해 baseDate와 period 파라미터로 Job을 시작한다")
  void runAggregation_startsJobForEachPeriodWithParameters() throws Exception {
    // given
    LocalDate baseDate = LocalDate.of(2026, 11, 30);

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
}