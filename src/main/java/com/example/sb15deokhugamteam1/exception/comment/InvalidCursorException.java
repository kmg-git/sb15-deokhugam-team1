package com.example.sb15deokhugamteam1.exception.comment;

import java.util.Map;

public class InvalidCursorException extends CommentException {
    public InvalidCursorException(String reason) {
        super(CommentErrorCode.INVALID_CURSOR, Map.of("reason", reason));
    }

    //핸들러는 cause를 처리하지 않지만, 디버그나 로그에 사용할 수 있다.
    public InvalidCursorException(String reason, Throwable cause) {
        this(reason);
        initCause(cause);
    }
}
