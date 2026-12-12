package com.comebackroom.domain.chat.response;

import com.comebackroom.global.response.SuccessCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ChatSuccessCode implements SuccessCode {

    CHAT_LIST_RETRIEVED(HttpStatus.OK, "채팅 목록이 성공적으로 조회되었습니다."),
    ;

    private final HttpStatus httpStatus;
    private final String message;
}
