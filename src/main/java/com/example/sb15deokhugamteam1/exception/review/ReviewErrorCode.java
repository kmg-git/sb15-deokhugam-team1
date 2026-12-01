
package com.example.sb15deokhugamteam1.exception.review;

import com.example.sb15deokhugamteam1.exception.ErrorCode;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
public enum ReviewErrorCode implements ErrorCode {

    REVIEW_NOT_FOUND(
            HttpStatus.NOT_FOUND,
            "REVIEW_01",
            "리뷰를 찾을 수 없습니다."
    ),

    REVIEW_FORBIDDEN(
            HttpStatus.FORBIDDEN,
            "REVIEW_02",
            "리뷰에 대한 권한이 없습니다."
    ),

    REVIEW_ALREADY_EXISTS(
            HttpStatus.CONFLICT,
            "REVIEW_03",
            "이미 해당 도서에 작성한 리뷰가 있습니다."
    ),

    REVIEW_INVALID_INPUT(
            HttpStatus.BAD_REQUEST,
            "REVIEW_04",
            "리뷰 입력값이 올바르지 않습니다."
    );

    private final HttpStatus status;
    private final String code;
    private final String message;

    ReviewErrorCode(HttpStatus status, String code, String message) {
        this.status = status;
        this.code = code;
        this.message = message;
    }
}
