package com.comebackroom.domain.reaction.exception;

import com.comebackroom.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ReactionErrorCode implements ErrorCode {

    INVALID_REACTION_TYPE(HttpStatus.BAD_REQUEST, "지원하지 않는 리액션입니다."),
    ;

    private final HttpStatus httpStatus;
    private final String message;
}
