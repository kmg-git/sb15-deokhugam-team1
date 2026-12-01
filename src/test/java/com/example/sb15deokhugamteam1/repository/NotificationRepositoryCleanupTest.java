package com.example.sb15deokhugamteam1.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.sb15deokhugamteam1.config.JpaConfig;
import com.example.sb15deokhugamteam1.config.PostgresTestConfig;
import com.example.sb15deokhugamteam1.entity.Book;
import com.example.sb15deokhugamteam1.entity.Notification;
import com.example.sb15deokhugamteam1.entity.Review;
import com.example.sb15deokhugamteam1.entity.User;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

// 알림 삭제 쿼리 두 가지를 실제 DB로 확인한다(Docker 필요).
//  - deleteConfirmedBefore: 오래된 알림 정리용. "확인한 시각"은 알림의 updatedAt이다(확인 처리할 때만 수정되므로)
//  - deleteByUserId: 사용자 완전 삭제용. 그 사용자가 받은 알림을 모두 지운다
@DataJpaTest(properties = {
        "spring.test.database.replace=NONE", "spring.jpa.hibernate.ddl-auto=none", "spring.sql.init.mode=always"})
@Import({JpaConfig.class, PostgresTestConfig.class})
public class NotificationRepositoryCleanupTest {

    // 삭제 기준 시각. 이보다 먼저 확인한 알림만 삭제 대상이다(기준 시각과 같으면 남긴다)
    private static final Instant THRESHOLD = Instant.parse("2026-11-20T00:00:00Z");
    private static final Instant JUST_BEFORE = THRESHOLD.minusSeconds(1);
    private static final Instant JUST_AFTER = THRESHOLD.plusSeconds(1);
    private static final long ONE_DAY_SECONDS = 24 * 60 * 60;
    private static final String HASH = "$2a$10$" + "a".repeat(53);

    @Autowired
    NotificationRepository notificationRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    BookRepository bookRepository;

    @Autowired
    ReviewRepository reviewRepository;

    @Autowired
    EntityManager entityManager;

    private User owner;
    private User other;
    private Review review;

    @BeforeEach
    void setUp() {
        owner = userRepository.save(new User("owner@test.com", "소유자", HASH));
        other = userRepository.save(new User("other@test.com", "다른 사람", HASH));
        Book book = bookRepository.save(new Book("제목", "저자", "설명", "출판사",
                 LocalDate.of(2026, 1, 1), null, null));
        review = reviewRepository.save(new Review(book, owner, "리뷰 내용", 5));
    }

    @Test
    @DisplayName("기준 시각보다 먼저 확인한 알림은 사용자와 상관없이 삭제하고 지운 개수를 돌려준다.")
    void deletesConfirmedNotificationOlderThanThreshold() {
        Notification ownerOId = saveNotification(owner, true, JUST_BEFORE);
        Notification otherOld = saveNotification(other, true, THRESHOLD.minusSeconds(ONE_DAY_SECONDS));

        int deleted = notificationRepository.deleteConfirmedBefore(THRESHOLD);

        assertThat(deleted).isEqualTo(2);
        assertThat(notificationRepository.existsById(ownerOId.getId())).isFalse();
        assertThat(notificationRepository.existsById(otherOld.getId())).isFalse();
    }

    @Test
    @DisplayName("기준 시각과 같거나 그 뒤에 확인된 알림은 남긴다.")
    void keepsNotificationsConfirmedAtOrAfterThreshold() {
        // 경계값 확인: 기준 시각과 정확히 같으면 아직 1주일이 지나지 않은 것으로 본다
        Notification atThreshold = saveNotification(owner, true, THRESHOLD);
        Notification afterThreshold = saveNotification(owner, true, JUST_AFTER);

        int deleted = notificationRepository.deleteConfirmedBefore(THRESHOLD);

        assertThat(deleted).isZero();
        assertThat(notificationRepository.existsById(atThreshold.getId())).isTrue();
        assertThat(notificationRepository.existsById(afterThreshold.getId())).isTrue();
    }

    @Test
    @DisplayName("아직 확인하지 않은 알림은 오래됐어도 남긴다.")
    void keepsUnconfirmedNotificationsEvenIfOld() {
        Notification unconfirmedOId = saveNotification(owner, false, THRESHOLD.minusSeconds(ONE_DAY_SECONDS));

        int deleted = notificationRepository.deleteConfirmedBefore(THRESHOLD);

        assertThat(deleted).isZero();
        assertThat(notificationRepository.existsById(unconfirmedOId.getId())).isTrue();
    }

    // 확인 여부와 확인 시각(updated_at)을 직접 정해야 해서, 저장 후 두 값을 바로 바꾼다
    private Notification saveNotification(User user, boolean confirmed, Instant updatedAt) {
        Notification notification = notificationRepository.saveAndFlush(Notification.create(user, review, "알림"));
        entityManager.createNativeQuery("update notifications set confirmed = :confirmed, updated_at = :updatedAt where id = :id")
                .setParameter("confirmed", confirmed)
                .setParameter("updatedAt", updatedAt)
                .setParameter("id", notification.getId())
                .executeUpdate();
        return notification;
    }

    @Test
    @DisplayName("사용자가 받은 알림만 확인 여부와 상관없이 모두 지우고 지운 개수를 돌려준다.")
    void deletesAllNotificationsOfUserOnly() {
        Notification ownerConfirmed = saveNotification(owner, true, THRESHOLD);
        Notification ownerUnConfirmed = saveNotification(owner, false, THRESHOLD);
        Notification othersNotification = saveNotification(other, false,THRESHOLD);

        int deleted = notificationRepository.deleteByUserId(owner.getId());

        assertThat(deleted).isEqualTo(2);
        assertThat(notificationRepository.existsById(ownerConfirmed.getId())).isFalse();
        assertThat(notificationRepository.existsById(ownerUnConfirmed.getId())).isFalse();
        // 다른 사용자의 알림은 그대로 남아 있어야 한다.
        assertThat(notificationRepository.existsById(othersNotification.getId())).isTrue();
    }

    @Test
    @DisplayName("받은 알림이 없는 사용자는 0을 돌려주고 다른 알림은 건드리지 않는다.")
    void deletesNothingWhenUserHasNoNotifications() {
        Notification othersNotification = saveNotification(other, true, THRESHOLD);

        int deleted = notificationRepository.deleteByUserId(owner.getId());

        assertThat(deleted).isZero();
        assertThat(notificationRepository.existsById(othersNotification.getId())).isTrue();
    }
}
