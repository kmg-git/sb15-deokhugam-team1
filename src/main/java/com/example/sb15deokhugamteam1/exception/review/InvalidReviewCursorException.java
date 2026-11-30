package com.example.sb15deokhugamteam1.exception.review;

import com.example.sb15deokhugamteam1.exception.BaseException;
import com.example.sb15deokhugamteam1.exception.CommonErrorCode;

public class InvalidReviewCursorException extends BaseException {

    public InvalidReviewCursorException() {
        super(CommonErrorCode.INVALID_INPUT, null);
    }
}
