package com.comebackroom.domain.chat.exception;

import com.comebackroom.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ChatErrorCode implements ErrorCode {

    INVALID_CHAT_CONTENT(HttpStatus.BAD_REQUEST, "채팅은 1자 이상 200자 이하로 입력해주세요."),
    ;

    private final HttpStatus httpStatus;
    private final String message;
}
