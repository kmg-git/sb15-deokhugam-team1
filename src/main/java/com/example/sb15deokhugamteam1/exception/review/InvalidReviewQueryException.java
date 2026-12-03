package com.example.sb15deokhugamteam1.exception.review;

import java.util.Map;

public class InvalidReviewQueryException extends ReviewException {

    public InvalidReviewQueryException(String reason) {
        super(
                ReviewErrorCode.REVIEW_INVALID_INPUT,
                Map.of("reason", reason)
        );
    }
}