package com.example.sb15deokhugamteam1.exception.review;

import java.util.Map;
import java.util.UUID;

public class ReviewAlreadyExistsException extends ReviewException {

    

    public ReviewAlreadyExistsException(UUID bookId) {
        super(
                ReviewErrorCode.REVIEW_ALREADY_EXISTS,
                Map.of("bookId", bookId)
        );
    }
}