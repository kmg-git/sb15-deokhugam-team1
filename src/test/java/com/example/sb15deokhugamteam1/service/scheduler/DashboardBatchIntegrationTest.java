package com.example.sb15deokhugamteam1.service.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.sb15deokhugamteam1.config.PostgresTestConfig;
import com.example.sb15deokhugamteam1.entity.Period;
import com.example.sb15deokhugamteam1.entity.PopularBook;
import com.example.sb15deokhugamteam1.repository.DashboardSnapshotDateRepository;
import com.example.sb15deokhugamteam1.repository.PopularBookRepository;
import com.example.sb15deokhugamteam1.service.PopularBookQueryService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.batch.autoconfigure.JobLauncherApplicationRunner;
import org.springframework.boot.batch.jdbc.autoconfigure.BatchDataSourceScriptDatabaseInitializer;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 실제 JobRepository로 배치 이력과 중복 실행 방지를 확인한다. (Docker 필요) */
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
@Import(PostgresTestConfig.class)
class DashboardBatchIntegrationTest {

    @Autowired
    DashboardBatchScheduler scheduler;

    @Autowired
    DashboardBatchLock batchLock;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DashboardSnapshotDateRepository snapshotDateRepository;

    @Autowired
    PopularBookRepository popularBookRepository;

    @Autowired
    PopularBookQueryService queryService;

    @Autowired
    BatchDataSourceScriptDatabaseInitializer batchInitializer;

    @Autowired
    ApplicationContext context;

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
        assertThat(context.getBeanNamesForType(JobLauncherApplicationRunner.class)).isEmpty();
    }

    @Test
    @DisplayName("여러 서버가 동시에 시작해도 기간마다 한 번만 집계하고 실패로 기록하지 않는다")
    void runsOncePerPeriodWhenStartedConcurrently(CapturedOutput output) throws Exception {
        LocalDate baseDate = LocalDate.of(2026, 11, 30);
        int servers = 4;
        CountDownLatch start = new CountDownLatch(1);

        ExecutorService executor = Executors.newFixedThreadPool(servers);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < servers; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    scheduler.runAggregation(baseDate);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(60, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(executionCount()).isEqualTo(Period.values().length);
        assertThat(completedCount()).isEqualTo(Period.values().length);
        assertThat(output).doesNotContain("대시보드 집계 실패");
    }

    @Test
    @DisplayName("집계 중 예외가 나도 잠금을 풀어 다음 집계를 막지 않는다")
    void releasesLockAfterFailure() {
        assertThatThrownBy(() -> batchLock.tryRun(() -> {
            throw new IllegalArgumentException("집계 실패");
        })).isInstanceOf(IllegalArgumentException.class);

        // 같은 연결은 잠금을 다시 얻을 수 있어서, 남은 잠금이 있는지 직접 확인한다
        assertThat(jdbc.queryForObject(
                "select count(*) from pg_locks where locktype = 'advisory'", Integer.class)).isZero();
    }

    @Test
    @DisplayName("기간별로 마지막에 성공한 기준일을 찾고, 실패한 집계는 무시한다")
    void findsLatestCompletedBaseDate() {
        assertThat(snapshotDateRepository.findLatest(Period.DAILY)).isEmpty();

        scheduler.runAggregation(LocalDate.of(2026, 11, 29));
        scheduler.runAggregation(LocalDate.of(2026, 11, 30));
        jdbc.update("""
                update batch_job_execution set status = 'FAILED'
                 where job_execution_id in (
                       select d.job_execution_id
                         from batch_job_execution_params d
                         join batch_job_execution_params p using (job_execution_id)
                        where d.parameter_value = '2026-11-30' and p.parameter_value = 'DAILY')
                """);

        assertThat(snapshotDateRepository.findLatest(Period.DAILY))
                .contains(LocalDate.of(2026, 11, 29));
        assertThat(snapshotDateRepository.findLatest(Period.WEEKLY))
                .contains(LocalDate.of(2026, 11, 30));
    }

    @Test
    @DisplayName("집계 결과가 비어 있는 날에는 며칠 전 순위를 보여주지 않는다")
    void doesNotExposeStaleRankingWhenLatestIsEmpty() {
        popularBookRepository.save(PopularBook.builder()
                .bookId(UUID.randomUUID()).title("예전 순위").author("저자")
                .period(Period.DAILY).baseDate(LocalDate.of(2026, 11, 21))
                .rank(1L).score(1.0).reviewCount(1L).rating(1.0).build());

        scheduler.runAggregation(LocalDate.of(2026, 11, 30));

        assertThat(queryService.getPopularBooks(Period.DAILY, null, null, "ASC", 10).content())
                .isEmpty();
    }

    @Test
    @DisplayName("강제 종료로 실행 중 이력이 남아도 다시 집계하고, 반복돼도 복구한다")
    void recoversInterruptedExecution() {
        LocalDate baseDate = LocalDate.of(2026, 11, 30);
        int periods = Period.values().length;
        scheduler.runAggregation(baseDate);

        for (int crash = 0; crash < 2; crash++) {
            // 완료 이력을 집계 중 종료된 상태로 되돌린다
            jdbc.update("update batch_job_execution set status = 'STARTED', end_time = null,"
                    + " exit_code = 'UNKNOWN' where status = 'COMPLETED'");
            jdbc.update("update batch_step_execution set status = 'STARTED', end_time = null,"
                    + " exit_code = 'EXECUTING' where status = 'COMPLETED'");

            scheduler.runAggregation(baseDate);

            assertThat(completedCount()).isEqualTo(periods);
            assertThat(jdbc.queryForObject("select count(*) from batch_job_execution"
                    + " where status = 'STARTED'", Integer.class)).isZero();
        }
    }

    @Test
    @DisplayName("배치 테이블이 없는 기존 DB에 테이블을 만들고, 이미 있으면 그대로 둔다")
    void createsMissingBatchTables() {
        jdbc.execute("drop table batch_job_execution_context, batch_step_execution_context,"
                + " batch_step_execution, batch_job_execution_params, batch_job_execution,"
                + " batch_job_instance");
        jdbc.execute("drop sequence batch_step_execution_seq, batch_job_execution_seq,"
                + " batch_job_instance_seq");

        batchInitializer.initializeDatabase();
        scheduler.runAggregation(LocalDate.of(2026, 11, 30));
        batchInitializer.initializeDatabase();

        assertThat(completedCount()).isEqualTo(Period.values().length);
    }

    // 배치 이력은 테스트 트랜잭션 밖에서 저장되므로 직접 지운다
    @BeforeEach
    @AfterEach
    void clean() {
        jdbc.execute("truncate batch_job_instance cascade");
        jdbc.execute("truncate popular_books, popular_reviews, power_users");
    }

    private Integer completedCount() {
        return jdbc.queryForObject(
                "select count(*) from batch_job_execution where status = 'COMPLETED'", Integer.class);
    }

    private Integer executionCount() {
        return jdbc.queryForObject("select count(*) from batch_job_execution", Integer.class);
    }
}
