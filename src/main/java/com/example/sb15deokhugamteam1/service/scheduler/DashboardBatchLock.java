package com.example.sb15deokhugamteam1.service.scheduler;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 여러 서버 중 한 곳에서만 대시보드 집계를 실행하게 하는 잠금.
 *
 * <p>PostgreSQL advisory lock은 연결에 묶이므로, 집계 중 서버가 죽어도 연결이 끊기면 자동으로 풀린다.
 */
@Component
@RequiredArgsConstructor
public class DashboardBatchLock {

    // 다른 용도의 advisory lock과 겹치지 않게 정한 임의의 값
    private static final long LOCK_KEY = 715_202_612_010L;

    private final DataSource dataSource;

    /** 잠금을 얻으면 실행하고 true, 다른 서버가 실행 중이면 실행하지 않고 false */
    public boolean tryRun(Runnable task) {
        try (Connection connection = dataSource.getConnection()) {
            if (!call(connection, "SELECT pg_try_advisory_lock(?)")) {
                return false;
            }
            try {
                task.run();
                return true;
            } finally {
                call(connection, "SELECT pg_advisory_unlock(?)");
            }
        } catch (SQLException e) {
            throw new IllegalStateException("대시보드 집계 잠금 처리에 실패했습니다.", e);
        }
    }

    private boolean call(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, LOCK_KEY);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() && result.getBoolean(1);
            }
        }
    }
}
