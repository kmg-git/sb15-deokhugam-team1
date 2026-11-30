package com.example.sb15deokhugamteam1.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import com.example.sb15deokhugamteam1.dto.page.CursorPageResponseNotificationDto;
import com.example.sb15deokhugamteam1.dto.request.NotificationUpdateRequest;
import com.example.sb15deokhugamteam1.dto.response.NotificationDto;
import com.example.sb15deokhugamteam1.entity.Notification;
import com.example.sb15deokhugamteam1.entity.Review;
import com.example.sb15deokhugamteam1.entity.User;
import com.example.sb15deokhugamteam1.exception.notification.NotificationForbiddenException;
import com.example.sb15deokhugamteam1.exception.notification.NotificationInvalidCursorException;
import com.example.sb15deokhugamteam1.exception.notification.NotificationNotFoundException;
import com.example.sb15deokhugamteam1.exception.user.UserNotFoundException;
import com.example.sb15deokhugamteam1.repository.NotificationRepository;
import com.example.sb15deokhugamteam1.repository.ReviewRepository;
import com.example.sb15deokhugamteam1.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;

//API용 메서드(목록 조회, 확인 상태 변경, 전체 확인)를 확인, 알림 생성(notify*)은 NotificationServiceTest
//레포지토리는 mock으로 대체하므로 DB 없이 서비스의 판단(다음 페이지 여부, 예외 조건)만 확인
@ExtendWith(MockitoExtension.class)
public class NotificationServiceApiTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID OTHER_ID = UUID.randomUUID();
    private static final UUID NOTIFICATION_ID = UUID.randomUUID();
    private static final UUID REVIEW_ID = UUID.randomUUID();
    // 알림 생성 시각. T1, T2, T3 순서
    private static final Instant T1 = Instant.parse("2026-11-26T01:00:00Z");
    private static final Instant T2 = Instant.parse("2026-11-26T02:00:00Z");
    private static final Instant T3 = Instant.parse("2026-11-26T03:00:00Z");
    // 한 페이지에 2개씩 보는 상황. 레포지토리가 3개를 돌려주면 다음 페이지
    private static final int LIMIT = 2;
    private static final String MESSAGE = "닉네임님이 나의 리뷰를 좋아합니다.";
    private static final String REVIEW_CONTENT = "리뷰 내용";

    @Mock
    NotificationRepository notificationRepository;

    @Mock
    UserRepository userRepository;

    @Mock
    ReviewRepository reviewRepository;

    // 알림 주인과 연결된 리뷰. 엔티티를 직접 만들지 않고 필요한 getter만 mock으로 정함
    @Mock
    User owner;

    @Mock
    Review review;

    @InjectMocks
    NotificationService notificationService;

    @Test
    @DisplayName("limit보다 많이 조회되면 limit개만 돌려주고 마지막 알림으로 다음 커서를 만든다")
    void findAllWithNextPage() {
        // 레포지토리가 limit(2)보다 1개 많은 3개를 돌려준 상황 = 다음 페이지가 있다
        givenUserExists();
        NotificationDto first = dto(T1);
        NotificationDto second = dto(T2);
        NotificationDto extra = dto(T3);
        given(notificationRepository.findPage(USER_ID, Sort.Direction.DESC, null, null, LIMIT))
                .willReturn(List.of(first, second, extra));
        given(notificationRepository.countByUserId(USER_ID)).willReturn(5L);

        CursorPageResponseNotificationDto response =
                notificationService.findAll(USER_ID, Sort.Direction.DESC, null, null, LIMIT);

        // 응답에는 2개만 담기고, 덤으로 조회한 3번째는 빠진다
        assertThat(response.content()).containsExactly(first, second);
        assertThat(response.hasNext()).isTrue();
        // 다음 커서는 이번 페이지의 마지막(second) 알림 기준이다
        assertThat(response.nextCursor()).isEqualTo(second.id().toString());
        assertThat(response.nextAfter()).isEqualTo(T2);
        assertThat(response.size()).isEqualTo(2);
        assertThat(response.totalElements()).isEqualTo(5L);
    }

    @Test
    @DisplayName("마지막 페이지면 다음 커서 없이 hasNext가 false다")
    void findAllOnLastPage() {
        // 레포지토리가 limit(2)개만 돌려준 상황 = 더 가져올 알림이 없다
        givenUserExists();
        NotificationDto first = dto(T1);
        NotificationDto second = dto(T2);
        given(notificationRepository.findPage(USER_ID, Sort.Direction.DESC, null, null, LIMIT))
                .willReturn(List.of(first, second));

        CursorPageResponseNotificationDto response =
                notificationService.findAll(USER_ID, Sort.Direction.DESC, null, null, LIMIT);

        assertThat(response.content()).containsExactly(first, second);
        assertThat(response.hasNext()).isFalse();
        assertThat(response.nextCursor()).isNull();
        assertThat(response.nextAfter()).isNull();
    }

    @Test
    @DisplayName("cursor 문자열을 알림 id로 바꿔서 레포지토리에 넘긴다")
    void findAllPassesCursorToRepository() {
        // 두 번째 페이지부터는 이전 응답의 cursor(알림 id)와 after(생성 시각)가 함께 온다
        givenUserExists();
        UUID cursorId = UUID.randomUUID();
        given(notificationRepository.findPage(USER_ID, Sort.Direction.ASC, cursorId, T1, LIMIT))
                .willReturn(List.of());

        CursorPageResponseNotificationDto response =
                notificationService.findAll(USER_ID, Sort.Direction.ASC, cursorId.toString(), T1, LIMIT);

        // 위 given과 같은 인자(UUID로 바뀐 cursor)로 호출됐을 때만 빈 목록이 나온다
        assertThat(response.content()).isEmpty();
        assertThat(response.hasNext()).isFalse();
    }

    @Test
    @DisplayName("사용자가 없으면 UserNotFoundException을 던진다")
    void findAllRejectsUnknownUser() {
        given(userRepository.findByIdAndDeletedAtIsNull(USER_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> notificationService.findAll(USER_ID, Sort.Direction.DESC, null, null, LIMIT))
                .isInstanceOf(UserNotFoundException.class);
    }

    @Test
    @DisplayName("cursor만 있고 after가 없으면 NotificationInvalidCursorException을 던진다")
    void findAllRejectsCursorWithoutAfter() {
        givenUserExists();

        assertThatThrownBy(() -> notificationService.findAll(
                USER_ID, Sort.Direction.DESC, UUID.randomUUID().toString(), null, LIMIT))
                .isInstanceOf(NotificationInvalidCursorException.class);
    }

    @Test
    @DisplayName("after만 있고 cursor가 없으면 NotificationInvalidCursorException을 던진다")
    void findAllRejectsAfterWithoutCursor() {
        givenUserExists();

        assertThatThrownBy(() -> notificationService.findAll(USER_ID, Sort.Direction.DESC, null, T1, LIMIT))
                .isInstanceOf(NotificationInvalidCursorException.class);
    }

    @Test
    @DisplayName("cursor가 UUID 형식이 아니면 NotificationInvalidCursorException을 던진다")
    void findAllRejectsMalformedCursor() {
        givenUserExists();

        assertThatThrownBy(() -> notificationService.findAll(USER_ID, Sort.Direction.DESC, "not-a-uuid", T1, LIMIT))
                .isInstanceOf(NotificationInvalidCursorException.class);
    }

    // ───────── 알림 하나 확인 처리 ─────────

    @Test
    @DisplayName("본인의 알림이면 확인 상태를 바꾸고 변경된 알림을 돌려준다")
    void updateConfirmedChangesStatus() {
        // 요청한 사용자는 탈퇴하지 않은 사용자다
        givenUserExists();
        // 알림 주인(owner)의 id가 요청한 USER_ID와 같은 상황
        Notification notification = Notification.create(owner, review, MESSAGE);
        given(notificationRepository.findById(NOTIFICATION_ID)).willReturn(Optional.of(notification));
        given(owner.getId()).willReturn(USER_ID);
        given(review.getId()).willReturn(REVIEW_ID);
        given(review.getContent()).willReturn(REVIEW_CONTENT);

        NotificationDto result =
                notificationService.updateConfirmed(NOTIFICATION_ID, USER_ID, new NotificationUpdateRequest(true));

        // 엔티티의 상태가 바뀌었는지, 응답 DTO에 그 값과 리뷰 정보가 담겼는지 확인한다
        assertThat(notification.getConfirmed()).isTrue();
        assertThat(result.confirmed()).isTrue();
        assertThat(result.userId()).isEqualTo(USER_ID);
        assertThat(result.reviewId()).isEqualTo(REVIEW_ID);
        assertThat(result.reviewContent()).isEqualTo(REVIEW_CONTENT);
        assertThat(result.message()).isEqualTo(MESSAGE);
        // updatedAt이 응답에 반영되도록 flush를 먼저 호출한다
        then(notificationRepository).should().flush();
    }

    @Test
    @DisplayName("알림이 없으면 NotificationNotFoundException을 던진다")
    void updateConfirmedNotFound() {
        givenUserExists();
        given(notificationRepository.findById(NOTIFICATION_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() ->
                notificationService.updateConfirmed(NOTIFICATION_ID, USER_ID, new NotificationUpdateRequest(true)))
                .isInstanceOf(NotificationNotFoundException.class);
    }

    @Test
    @DisplayName("다른 사람의 알림이면 NotificationForbiddenException을 던지고 상태를 바꾸지 않는다")
    void updateConfirmedForbidden() {
        // 요청한 사람(OTHER_ID)도 탈퇴하지 않은 사용자라서, 사용자 확인은 통과하고 소유자 확인에서 막힌다
        given(userRepository.findByIdAndDeletedAtIsNull(OTHER_ID)).willReturn(Optional.of(owner));
        // 알림 주인은 USER_ID인데, 요청한 사람은 OTHER_ID인 상황
        Notification notification = Notification.create(owner, review, MESSAGE);
        given(notificationRepository.findById(NOTIFICATION_ID)).willReturn(Optional.of(notification));
        given(owner.getId()).willReturn(USER_ID);

        assertThatThrownBy(() ->
                notificationService.updateConfirmed(NOTIFICATION_ID, OTHER_ID, new NotificationUpdateRequest(true)))
                .isInstanceOf(NotificationForbiddenException.class);
        // 예외가 난 뒤에도 알림은 아직 확인 전(false) 상태여야 한다
        assertThat(notification.getConfirmed()).isFalse();
    }

    @Test
    @DisplayName("탈퇴한 사용자는 UserNotFoundException을 던지고 알림을 조회하거나 바꾸지 않는다.")
    void updateConfirmedRejectsWithdrawnUser() {
        // 탈퇴(논리 삭제)한 사용자는 findByIdAndDeletedAtIsNull이 빈 Optional을 돌려준다.
        given(userRepository.findByIdAndDeletedAtIsNull(USER_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> notificationService.updateConfirmed(NOTIFICATION_ID, USER_ID, new NotificationUpdateRequest(true)))
                .isInstanceOf(UserNotFoundException.class);
        // 사용자 확인에서 막혔으니 알림은 조회조차 하지 않아야 한다
        then(notificationRepository).shouldHaveNoInteractions();
    }

    // ───────── 알림 전체 확인 처리 ─────────

    @Test
    @DisplayName("전체 확인하면 사용자의 알림을 한 번에 확인 처리한다")
    void markAllAsReadConfirmsUnread() {
        givenUserExists();

        notificationService.markAllAsRead(USER_ID);

        // 시각은 호출 시점에 정해지므로 값은 따지지 않고, 이 사용자 id로 한 번 호출됐는지만 확인한다
        then(notificationRepository).should().markAllAsRead(eq(USER_ID), any(Instant.class));
    }

    @Test
    @DisplayName("전체 확인할 때 사용자가 없으면 UserNotFoundException을 던지고 아무것도 바꾸지 않는다")
    void markAllAsReadRejectsUnknownUser() {
        given(userRepository.findByIdAndDeletedAtIsNull(USER_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> notificationService.markAllAsRead(USER_ID))
                .isInstanceOf(UserNotFoundException.class);
        // 예외가 났으니 UPDATE는 실행되면 안 된다
        then(notificationRepository).should(never()).markAllAsRead(any(), any());
    }

    // ───────── 테스트 준비용 메서드 ─────────

    /** 사용자가 존재하는 상황을 만든다 (탈퇴하지 않은 사용자를 찾으면 owner를 돌려준다) */
    private void givenUserExists() {
        given(userRepository.findByIdAndDeletedAtIsNull(USER_ID)).willReturn(Optional.of(owner));
    }

    /** 생성 시각만 다른 미확인 알림 DTO를 만든다. id는 매번 새로 만들어 서로 구분된다 */
    private NotificationDto dto(Instant createdAt) {
        return new NotificationDto(
                UUID.randomUUID(), USER_ID, REVIEW_ID, REVIEW_CONTENT, MESSAGE, false, createdAt, createdAt);
    }
}
