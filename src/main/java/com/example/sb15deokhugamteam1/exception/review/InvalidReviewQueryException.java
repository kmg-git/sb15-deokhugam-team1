
package com.example.sb15deokhugamteam1.exception.review;

import com.example.sb15deokhugamteam1.exception.BaseException;

import java.util.Map;

public class InvalidReviewQueryException extends BaseException {

    public InvalidReviewQueryException(String reason) {
        super(
                ReviewErrorCode.REVIEW_INVALID_INPUT,
                Map.of("reason", reason)
        );
    }
}
