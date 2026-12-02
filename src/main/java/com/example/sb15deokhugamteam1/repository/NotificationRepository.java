package com.example.sb15deokhugamteam1.repository;

import com.example.sb15deokhugamteam1.entity.Notification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, UUID>, NotificationQueryRepository {

    long countByUserId(UUID userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update Notification n
               set n.confirmed = true, n.updatedAt = :now
             where n.user.id = :userId and n.confirmed = false
            """)
    int markAllAsRead(@Param("userId") UUID userId, @Param("now") Instant now);

    /**
     * 확인한 지 기준 시각(threshold)보다 오래된 알림을 한 번의 DELETE로 지우고, 지운 개수를 돌려준다.
     * 확인한 시각은 updatedAt이다(확인 처리할 때만 알림이 수정된다). 기준 시각과 같은 알림은 지우지 않는다.
     * 확인하지 않은 알림은 아무리 오래돼도 지우지 않는다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Notification n where n.confirmed = true and n.updatedAt < :threshold")
    int deleteConfirmedBefore(@Param("threshold") Instant threshold);

    /**
     * 사용자가 받은 알림을 모두 지우고, 지운 개수를 돌려준다. 사용자 완전 삭제 때 사용한다.
     * 알림은 항상 리뷰 작성자에게만 가므로, 이 사용자의 리뷰에 걸린 알림도 함께 지워진다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Notification n where n.user.id = :userId")
    int deleteByUserId(@Param("userId") UUID userId);
}
