package com.example.sb15deokhugamteam1.service.scheduler;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.sb15deokhugamteam1.entity.Period;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DashboardBatchMetricsTest {

    private SimpleMeterRegistry registry;
    private DashboardBatchMetrics metrics;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        metrics = new DashboardBatchMetrics(registry);
    }

    @Test
    @DisplayName("성공을 기록하면 타이머가 늘고 마지막 성공 시각이 갱신된다")
    void recordAggregation_success_updatesTimerAndGauge() {
        metrics.recordAggregation(Period.DAILY, DashboardBatchMetrics.SUCCESS, 120);

        assertThat(registry.get("dashboard.batch.aggregation")
                .tag("period", "DAILY").tag("result", "success")
                .timer().count()).isEqualTo(1);
        assertThat(registry.get("dashboard.batch.last.success.epoch")
                .tag("period", "DAILY").gauge().value()).isPositive();
    }

    @Test
    @DisplayName("실패를 기록해도 마지막 성공 시각은 바뀌지 않는다")
    void recordAggregation_failed_doesNotUpdateLastSuccess() {
        metrics.recordAggregation(Period.WEEKLY, DashboardBatchMetrics.FAILED, 50);

        assertThat(registry.get("dashboard.batch.aggregation")
                .tag("period", "WEEKLY").tag("result", "failed")
                .timer().count()).isEqualTo(1);
        assertThat(registry.get("dashboard.batch.last.success.epoch")
                .tag("period", "WEEKLY").gauge().value()).isZero();
    }

    @Test
    @DisplayName("잠금 건너뜀과 누락 보충 실행 횟수가 카운트된다")
    void counters_increment() {
        metrics.lockSkipped();
        metrics.lockSkipped();
        metrics.catchUpTriggered();

        assertThat(registry.get("dashboard.batch.lock.skipped").counter().count())
                .isEqualTo(2);
        assertThat(registry.get("dashboard.batch.catchup.triggered").counter().count())
                .isEqualTo(1);
    }
}