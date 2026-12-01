package com.example.sb15deokhugamteam1.controller;

import com.example.sb15deokhugamteam1.dto.page.CursorPageResponseNotificationDto;
import com.example.sb15deokhugamteam1.dto.request.NotificationUpdateRequest;
import com.example.sb15deokhugamteam1.dto.response.NotificationDto;
import com.example.sb15deokhugamteam1.service.NotificationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 사용자·알림이 없거나 권한이 없는 경우의 예외는 GlobalExceptionHandler가 알맞은 HTTP 상태로 바꿔 준다.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/notifications")
public class NotificationController {

    // 프론트엔드가 모든 요청에 로그인한 사용자 id를 담아 보내는 헤더
    private static final String REQUEST_USER_ID = "Deokhugam-Request-User-ID";

    private final NotificationService notificationService;

    /**
     * 알림 목록 조회.
     * 첫 페이지는 cursor·after 없이 요청하고, 다음 페이지는 이전 응답의 nextCursor·nextAfter를 그대로 보낸다.
     * limit이 1보다 작으면 400(@Positive).
     */
    @GetMapping
    public CursorPageResponseNotificationDto getNotifications(
            @RequestParam("userId") UUID userId,
            @RequestParam(name = "direction", defaultValue = "DESC") Sort.Direction direction,
            @RequestParam(name = "cursor", required = false) String cursor,
            @RequestParam(name = "after", required = false) Instant after,
            @RequestParam(name = "limit", defaultValue = "20") @Positive int limit
    ) {
        return notificationService.findAll(userId, direction, cursor, after, limit);
    }

    /**
     * 알림 전체 확인 처리. 응답 본문 없이 204를 돌려준다.
     * 경로가 "/{notificationId}"와 겹쳐 보이지만, 스프링은 고정 경로("read-all")를 먼저 연결하므로 구분된다.
     */
    @PatchMapping("/read-all")
    public ResponseEntity<Void> markAllAsRead(@RequestHeader(REQUEST_USER_ID) UUID userId) {
        notificationService.markAllAsRead(userId);
        return ResponseEntity.noContent().build();
    }

    /**
     * 알림 하나의 확인 상태 변경.
     * 누가 요청했는지는 헤더의 사용자 id로 알고, 서비스가 본인의 알림인지 확인한다.
     * 본문에 confirmed가 없으면 400(@Valid + NotificationUpdateRequest의 @NotNull).
     */
    @PatchMapping("/{notificationId}")
    public NotificationDto updateConfirmed(
            @PathVariable("notificationId") UUID notificationId,
            @RequestHeader(REQUEST_USER_ID) UUID userId,
            @Valid @RequestBody NotificationUpdateRequest request
    ) {
        return notificationService.updateConfirmed(notificationId, userId, request);
    }
}
