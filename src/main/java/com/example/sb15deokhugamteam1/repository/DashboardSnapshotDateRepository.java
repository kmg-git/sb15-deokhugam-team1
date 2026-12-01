package com.example.sb15deokhugamteam1.repository;

import com.example.sb15deokhugamteam1.entity.Period;
import java.time.LocalDate;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * 기간별로 마지막에 성공한 집계의 기준일을 배치 이력에서 찾는다.
 *
 * <p>순위 테이블의 최신 날짜를 쓰면 집계 결과가 비어 있는 날에 며칠 전 순위가 나온다.
 */
@Repository
@RequiredArgsConstructor
public class DashboardSnapshotDateRepository {

    private final JdbcClient jdbcClient;

    public Optional<LocalDate> findLatest(Period period) {
        return jdbcClient.sql("""
                        SELECT d.parameter_value
                        FROM batch_job_execution e
                        JOIN batch_job_instance i ON i.job_instance_id = e.job_instance_id
                        JOIN batch_job_execution_params d
                          ON d.job_execution_id = e.job_execution_id AND d.parameter_name = 'baseDate'
                        JOIN batch_job_execution_params p
                          ON p.job_execution_id = e.job_execution_id AND p.parameter_name = 'period'
                        WHERE i.job_name = 'dashboardRankingJob'
                          AND e.status = 'COMPLETED'
                          AND p.parameter_value = :period
                        ORDER BY d.parameter_value DESC
                        LIMIT 1
                        """)
                .param("period", period.name())
                .query(String.class)
                .optional()
                .map(LocalDate::parse);
    }
}
