package com.example.sb15deokhugamteam1.service.scheduler;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.sb15deokhugamteam1.config.PostgresTestConfig;
import com.example.sb15deokhugamteam1.entity.Period;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 실제 JobRepository로 배치 이력과 중복 실행 방지를 확인한다. (Docker 필요) */
@SpringBootTest
@Import(PostgresTestConfig.class)
class DashboardBatchIntegrationTest {

    @Autowired
    DashboardBatchScheduler scheduler;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("기간마다 실행 이력을 남기고, 같은 기준일은 다시 실행하지 않으며, 강제 재실행은 허용한다")
    void recordsHistoryAndPreventsDuplicateRun() {
        LocalDate baseDate = LocalDate.of(2026, 11, 30);
        int periods = Period.values().length;

        scheduler.runAggregation(baseDate);
        assertThat(completedCount()).isEqualTo(periods);

        scheduler.runAggregation(baseDate);
        assertThat(executionCount()).isEqualTo(periods);

        scheduler.runAggregation(baseDate, true);
        assertThat(completedCount()).isEqualTo(periods * 2);
    }

    @Test
    @DisplayName("앱을 켜는 것만으로는 집계가 실행되지 않는다")
    void doesNotRunOnStartup() {
        Integer withoutPeriod = jdbc.queryForObject("""
                select count(*) from batch_job_execution e
                 where not exists (select 1 from batch_job_execution_params p
                                    where p.job_execution_id = e.job_execution_id
                                      and p.parameter_name = 'period')
                """, Integer.class);
        assertThat(withoutPeriod).isZero();
    }

    private Integer completedCount() {
        return jdbc.queryForObject(
                "select count(*) from batch_job_execution where status = 'COMPLETED'", Integer.class);
    }

    private Integer executionCount() {
        return jdbc.queryForObject("select count(*) from batch_job_execution", Integer.class);
    }
}
