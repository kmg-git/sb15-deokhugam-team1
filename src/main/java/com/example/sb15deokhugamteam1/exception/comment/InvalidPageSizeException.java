package com.example.sb15deokhugamteam1.exception.comment;

import java.util.Map;

public class InvalidPageSizeException extends CommentException {
    public InvalidPageSizeException(int limit) {
        super(CommentErrorCode.INVALID_PAGE_SIZE, Map.of("limit", limit));
    }
}
