package com.example.sb15deokhugamteam1.exception.notification;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/** cursor를 UUID로 읽을 수 없거나, cursor·after 중 하나만 왔을 때 → 400 */
public class NotificationInvalidCursorException extends NotificationException {

    public NotificationInvalidCursorException(String cursor, Instant after) {
        super(NotificationErrorCode.NOTIFICATION_INVALID_CURSOR, details(cursor, after));
    }

    // Map.of는 null 값을 받지 못해(NPE) 둘 중 하나만 와도 담을 수 있게 HashMap 사용
    private static Map<String, Object> details(String cursor, Instant after) {
        Map<String, Object> details = new HashMap<>();
        details.put("cursor", cursor);
        details.put("after", after);
        return details;
    }
}
