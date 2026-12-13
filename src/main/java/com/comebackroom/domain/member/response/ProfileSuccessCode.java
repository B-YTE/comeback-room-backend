package com.comebackroom.domain.member.response;

import com.comebackroom.global.response.SuccessCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ProfileSuccessCode implements SuccessCode {

    PROFILE_FOUND(HttpStatus.OK, "프로필 조회에 성공했습니다."),
    NICKNAME_UPDATED(HttpStatus.OK, "닉네임이 수정되었습니다.");

    private final HttpStatus httpStatus;
    private final String message;
}
