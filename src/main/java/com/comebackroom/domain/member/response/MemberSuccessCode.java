package com.comebackroom.domain.member.response;

import com.comebackroom.global.response.SuccessCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum MemberSuccessCode implements SuccessCode {

    MEMBER_DELETED(HttpStatus.OK, "회원 탈퇴가 완료되었습니다.");

    private final HttpStatus httpStatus;
    private final String message;
}
