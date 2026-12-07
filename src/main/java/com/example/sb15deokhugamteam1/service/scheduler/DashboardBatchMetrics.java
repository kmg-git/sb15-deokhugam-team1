package com.example.sb15deokhugamteam1.service.scheduler;

import com.example.sb15deokhugamteam1.entity.Period;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/**
 * 대시보드 집계 배치의 실행 결과를 Micrometer 지표로 남긴다.
 *
 * <ul>
 *   <li>dashboard.batch.aggregation: 기간·결과별 실행 횟수와 소요 시간 (Timer)</li>
 *   <li>dashboard.batch.last.success.epoch: 기간별 마지막 성공 시각 (Gauge, epoch seconds)</li>
 *   <li>dashboard.batch.lock.skipped: 다른 서버가 실행 중이라 건너뛴 횟수 (Counter)</li>
 *   <li>dashboard.batch.catchup.triggered: 누락 집계 보충 실행 횟수 (Counter)</li>
 * </ul>
 */
@Component
public class DashboardBatchMetrics {

    public static final String SUCCESS = "success";
    public static final String FAILED = "failed";
    public static final String SKIPPED = "skipped";

    private final MeterRegistry registry;
    // Gauge는 대상 객체를 약한 참조로 잡으므로 강한 참조를 따로 들고 있는다
    private final Map<Period, AtomicLong> lastSuccess = new EnumMap<>(Period.class);

    public DashboardBatchMetrics(MeterRegistry registry) {
        this.registry = registry;
        for (Period period : Period.values()) {
            AtomicLong holder = new AtomicLong(0);
            lastSuccess.put(period, holder);
            Gauge.builder("dashboard.batch.last.success.epoch", holder, AtomicLong::get)
                    .description("마지막 집계 성공 시각 (epoch seconds), 성공 이력이 없으면 0")
                    .tag("period", period.name())
                    .register(registry);
        }
    }

    /** result: SUCCESS / FAILED / SKIPPED */
    public void recordAggregation(Period period, String result, long elapsedMillis) {
        Timer.builder("dashboard.batch.aggregation")
                .description("대시보드 집계 실행 결과와 소요 시간")
                .tag("period", period.name())
                .tag("result", result)
                .register(registry)
                .record(elapsedMillis, TimeUnit.MILLISECONDS);

        if (SUCCESS.equals(result)) {
            lastSuccess.get(period).set(Instant.now().getEpochSecond());
        }
    }

    public void lockSkipped() {
        registry.counter("dashboard.batch.lock.skipped").increment();
    }

    public void catchUpTriggered() {
        registry.counter("dashboard.batch.catchup.triggered").increment();
    }
}