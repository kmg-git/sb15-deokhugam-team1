package com.example.sb15deokhugamteam1.exception.notification;

import com.example.sb15deokhugamteam1.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum NotificationErrorCode implements ErrorCode {
    // 알림 id에 해당하는 알림이 없을 때
    NOTIFICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "NOTIFICATION_01", "알림을 찾을 수 없습니다."),
    // 다른 사람의 알림을 수정하려 할 때
    NOTIFICATION_FORBIDDEN(HttpStatus.FORBIDDEN, "NOTIFICATION_02", "본인의 알림만 수정할 수 있습니다."),
    // 목록 조회의 cursor·after 값이 잘못됐을 때(UUID 형식이 아니거나 둘 중 하나만 온 경우)
    NOTIFICATION_INVALID_CURSOR(HttpStatus.BAD_REQUEST, "NOTIFICATION_03", "커서 값이 올바르지 않습니다.");

    private final HttpStatus status;
    private final String code;
    private final String message;

    NotificationErrorCode(HttpStatus status, String code, String message) {
        this.status = status;
        this.code = code;
        this.message = message;
    }
}
