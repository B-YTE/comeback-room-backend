package com.comebackroom.domain.reaction.exception;

import com.comebackroom.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ReactionErrorCode implements ErrorCode {

    INVALID_REACTION_TYPE(HttpStatus.BAD_REQUEST, "지원하지 않는 리액션입니다."),
    REACTION_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "리액션을 너무 빠르게 보내고 있어요."),
    ;

    private final HttpStatus httpStatus;
    private final String message;
}
