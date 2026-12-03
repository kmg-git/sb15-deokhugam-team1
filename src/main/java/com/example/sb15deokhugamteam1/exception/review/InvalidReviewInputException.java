package com.example.sb15deokhugamteam1.exception.review;

import java.util.Map;

public class InvalidReviewInputException extends ReviewException {

    public InvalidReviewInputException(String reason) {
        super(
                ReviewErrorCode.REVIEW_INVALID_INPUT,
                Map.of("reason", reason)
        );
    }
}