package com.example.sb15deokhugamteam1.controller;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.sb15deokhugamteam1.dto.page.CursorPageResponseNotificationDto;
import com.example.sb15deokhugamteam1.dto.request.NotificationUpdateRequest;
import com.example.sb15deokhugamteam1.dto.response.NotificationDto;
import com.example.sb15deokhugamteam1.exception.notification.NotificationForbiddenException;
import com.example.sb15deokhugamteam1.exception.notification.NotificationInvalidCursorException;
import com.example.sb15deokhugamteam1.exception.notification.NotificationNotFoundException;
import com.example.sb15deokhugamteam1.exception.user.UserNotFoundException;
import com.example.sb15deokhugamteam1.service.NotificationService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// 알림 컨트롤러가 요청을 올바르게 읽어 서비스에 넘기고, 결과·예외를 알맞은 HTTP 응답으로 바꾸는지 확인한다.
// 서비스는 mock으로 대체하므로 알림을 실제로 조회·수정하는 로직은 NotificationServiceApiTest에서 확인한다.
@WebMvcTest(NotificationController.class)
public class NotificationControllerTest {

    private static final String NOTIFICATIONS_URL = "/api/notifications";
    private static final String NOTIFICATION_URL = NOTIFICATIONS_URL + "/{notificationId}";
    private static final String READ_ALL_URL = NOTIFICATIONS_URL + "/read-all";
    // 프론트엔드가 모든 요청에 로그인한 사용자 id를 담아 보내는 헤더
    private static final String REQUEST_USER_ID = "Deokhugam-Request-User-ID";

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID NOTIFICATION_ID = UUID.randomUUID();
    private static final UUID REVIEW_ID = UUID.randomUUID();
    private static final String MESSAGE = "닉네임님이 나의 리뷰를 좋아합니다.";
    private static final String REVIEW_CONTENT = "리뷰 내용";
    private static final Instant CREATED_AT = Instant.parse("2026-11-26T01:00:00Z");
    // 목록 조회에서 쓰는 기본값(API 명세와 같다)
    private static final int DEFAULT_LIMIT = 20;

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    NotificationService notificationService;

    // ───────── GET /api/notifications : 알림 목록 조회 ─────────

    @Test
    @DisplayName("조회 조건을 모두 주면 그대로 서비스에 넘기고 목록 응답을 돌려준다")
    void getNotificationsWithAllParams() throws Exception {
        UUID cursor = UUID.randomUUID();
        UUID nextCursor = UUID.randomUUID();
        Instant after = Instant.parse("2026-11-26T02:00:00Z");
        Instant nextAfter = Instant.parse("2026-11-26T00:30:00Z");
        given(notificationService.findAll(USER_ID, Sort.Direction.ASC, cursor.toString(), after, 10))
                .willReturn(new CursorPageResponseNotificationDto(
                        List.of(notificationDto(false)), nextCursor.toString(), nextAfter, 1, 5L, true));

        mockMvc.perform(get(NOTIFICATIONS_URL)
                        .param("userId", USER_ID.toString())
                        .param("direction", "ASC")
                        .param("cursor", cursor.toString())
                        .param("after", after.toString())
                        .param("limit", "10"))
                .andExpect(status().isOk())
                // 목록 안의 알림 한 건
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(NOTIFICATION_ID.toString()))
                .andExpect(jsonPath("$.content[0].userId").value(USER_ID.toString()))
                .andExpect(jsonPath("$.content[0].reviewId").value(REVIEW_ID.toString()))
                .andExpect(jsonPath("$.content[0].reviewContent").value(REVIEW_CONTENT))
                .andExpect(jsonPath("$.content[0].message").value(MESSAGE))
                .andExpect(jsonPath("$.content[0].confirmed").value(false))
                .andExpect(jsonPath("$.content[0].createdAt").exists())
                // 다음 페이지를 위한 정보
                .andExpect(jsonPath("$.nextCursor").value(nextCursor.toString()))
                .andExpect(jsonPath("$.nextAfter").exists())
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.hasNext").value(true));
        verify(notificationService).findAll(USER_ID, Sort.Direction.ASC, cursor.toString(), after, 10);
    }

    @Test
    @DisplayName("userId만 주면 direction은 DESC, limit은 20으로 조회하고 마지막 페이지에는 다음 커서가 없다")
    void getNotificationsWithDefaults() throws Exception {
        // 서비스가 빈 마지막 페이지(다음 커서 없음)를 돌려주도록 정한다
        given(notificationService.findAll(USER_ID, Sort.Direction.DESC, null, null, DEFAULT_LIMIT))
                .willReturn(new CursorPageResponseNotificationDto(List.of(), null, null, 0, 0L, false));

        mockMvc.perform(get(NOTIFICATIONS_URL).param("userId", USER_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.nextCursor").doesNotExist())
                .andExpect(jsonPath("$.nextAfter").doesNotExist())
                .andExpect(jsonPath("$.hasNext").value(false));
        // 기본값이 서비스까지 제대로 전달됐는지 확인한다
        verify(notificationService).findAll(USER_ID, Sort.Direction.DESC, null, null, DEFAULT_LIMIT);
    }

    @Test
    @DisplayName("userId가 없으면 400을 돌려주고 서비스를 부르지 않는다")
    void getNotificationsWithoutUserId() throws Exception {
        mockMvc.perform(get(NOTIFICATIONS_URL))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_01"));
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("userId가 UUID 형식이 아니면 400을 돌려준다")
    void getNotificationsWithMalformedUserId() throws Exception {
        mockMvc.perform(get(NOTIFICATIONS_URL).param("userId", "not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_01"));
        verifyNoInteractions(notificationService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1"})
    @DisplayName("limit이 1보다 작으면 400을 돌려준다")
    void getNotificationsWithNonPositiveLimit(String limit) throws Exception {
        mockMvc.perform(get(NOTIFICATIONS_URL)
                        .param("userId", USER_ID.toString())
                        .param("limit", limit))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_01"));
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("direction이 ASC·DESC가 아니면 400을 돌려준다")
    void getNotificationsWithInvalidDirection() throws Exception {
        mockMvc.perform(get(NOTIFICATIONS_URL)
                        .param("userId", USER_ID.toString())
                        .param("direction", "UP"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_01"));
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("사용자가 없으면 서비스가 던진 예외가 404 응답이 된다")
    void getNotificationsUserNotFound() throws Exception {
        given(notificationService.findAll(USER_ID, Sort.Direction.DESC, null, null, DEFAULT_LIMIT))
                .willThrow(new UserNotFoundException(USER_ID));

        mockMvc.perform(get(NOTIFICATIONS_URL).param("userId", USER_ID.toString()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_02"));
    }

    @Test
    @DisplayName("커서가 잘못되면 서비스가 던진 예외가 400 응답(NOTIFICATION_03)이 된다")
    void getNotificationsInvalidCursor() throws Exception {
        given(notificationService.findAll(USER_ID, Sort.Direction.DESC, "bad", null, DEFAULT_LIMIT))
                .willThrow(new NotificationInvalidCursorException("bad", null));

        mockMvc.perform(get(NOTIFICATIONS_URL)
                        .param("userId", USER_ID.toString())
                        .param("cursor", "bad"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_03"));
    }

    // ───────── PATCH /api/notifications/{notificationId} : 알림 하나 확인 처리 ─────────

    @Test
    @DisplayName("헤더의 사용자 id와 본문의 confirmed를 서비스에 넘기고 변경된 알림을 돌려준다")
    void updateConfirmed() throws Exception {
        given(notificationService.updateConfirmed(NOTIFICATION_ID, USER_ID, new NotificationUpdateRequest(true)))
                .willReturn(notificationDto(true));

        mockMvc.perform(patch(NOTIFICATION_URL, NOTIFICATION_ID)
                        .header(REQUEST_USER_ID, USER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"confirmed":true}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(NOTIFICATION_ID.toString()))
                .andExpect(jsonPath("$.userId").value(USER_ID.toString()))
                .andExpect(jsonPath("$.confirmed").value(true));
        verify(notificationService).updateConfirmed(NOTIFICATION_ID, USER_ID, new NotificationUpdateRequest(true));
    }

    @Test
    @DisplayName("사용자 id 헤더가 없으면 400을 돌려주고 서비스를 부르지 않는다")
    void updateConfirmedWithoutHeader() throws Exception {
        mockMvc.perform(patch(NOTIFICATION_URL, NOTIFICATION_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"confirmed":true}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_01"));
        verifyNoInteractions(notificationService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"confirmed\":null}"})
    @DisplayName("confirmed가 없거나 null이면 400을 돌려주고 어느 필드가 문제인지 알려준다")
    void updateConfirmedWithoutConfirmed(String body) throws Exception {
        mockMvc.perform(patch(NOTIFICATION_URL, NOTIFICATION_ID)
                        .header(REQUEST_USER_ID, USER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_01"))
                .andExpect(jsonPath("$.details.confirmed").exists());
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("알림 id가 UUID 형식이 아니면 400을 돌려준다")
    void updateConfirmedWithMalformedId() throws Exception {
        mockMvc.perform(patch(NOTIFICATION_URL, "not-a-uuid")
                        .header(REQUEST_USER_ID, USER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"confirmed":true}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_01"));
        verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("알림이 없으면 서비스가 던진 예외가 404 응답(NOTIFICATION_01)이 된다")
    void updateConfirmedNotFound() throws Exception {
        given(notificationService.updateConfirmed(NOTIFICATION_ID, USER_ID, new NotificationUpdateRequest(true)))
                .willThrow(new NotificationNotFoundException(NOTIFICATION_ID));

        mockMvc.perform(patch(NOTIFICATION_URL, NOTIFICATION_ID)
                        .header(REQUEST_USER_ID, USER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"confirmed":true}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_01"));
    }

    @Test
    @DisplayName("다른 사람의 알림이면 서비스가 던진 예외가 403 응답(NOTIFICATION_02)이 된다")
    void updateConfirmedForbidden() throws Exception {
        given(notificationService.updateConfirmed(NOTIFICATION_ID, USER_ID, new NotificationUpdateRequest(true)))
                .willThrow(new NotificationForbiddenException(NOTIFICATION_ID, USER_ID));

        mockMvc.perform(patch(NOTIFICATION_URL, NOTIFICATION_ID)
                        .header(REQUEST_USER_ID, USER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"confirmed":true}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_02"));
    }

    // ───────── PATCH /api/notifications/read-all : 전체 확인 처리 ─────────

    @Test
    @DisplayName("전체 확인하면 헤더의 사용자 id로 서비스를 한 번 부르고 204를 돌려준다")
    void markAllAsRead() throws Exception {
        // 프론트엔드는 본문으로 {}를 보낸다. 본문은 쓰지 않으므로 있어도 상관없다
        mockMvc.perform(patch(READ_ALL_URL)
                        .header(REQUEST_USER_ID, USER_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        verify(notificationService).markAllAsRead(USER_ID);
        // "read-all"이 알림 id({notificationId})로 잘못 연결돼 updateConfirmed가 불리지 않았는지도 함께 확인한다
        verifyNoMoreInteractions(notificationService);
    }

    @Test
    @DisplayName("전체 확인할 때 사용자 id 헤더가 없으면 400을 돌려준다")
    void markAllAsReadWithoutHeader() throws Exception {
        mockMvc.perform(patch(READ_ALL_URL))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_01"));
        verifyNoInteractions(notificationService);
    }

    // ── 서비스 예외: 서비스가 던진 예외가 GlobalExceptionHandler를 거쳐 HTTP 응답이 된다 ──

    @Test
    @DisplayName("전체 확인할 때 사용자가 없으면 서비스가 던진 예외가 404 응답이 된다")
    void markAllAsReadUserNotFound() throws Exception {
        willThrow(new UserNotFoundException(USER_ID)).given(notificationService).markAllAsRead(USER_ID);

        mockMvc.perform(patch(READ_ALL_URL).header(REQUEST_USER_ID, USER_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_02"));
    }

    // ───────── 테스트 준비용 메서드 ─────────

    /** 확인 여부만 다른 알림 응답 DTO를 만든다 */
    private static NotificationDto notificationDto(boolean confirmed) {
        return new NotificationDto(
                NOTIFICATION_ID, USER_ID, REVIEW_ID, REVIEW_CONTENT, MESSAGE, confirmed, CREATED_AT, CREATED_AT);
    }
}
