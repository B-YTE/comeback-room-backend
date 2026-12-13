package com.comebackroom.domain.auth.response;

import com.comebackroom.global.response.SuccessCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum AuthSuccessCode implements SuccessCode {

    LOGIN_ID_FOUND(HttpStatus.OK, "아이디 조회에 성공했습니다."),
    MEMBER_CREATED(HttpStatus.CREATED, "회원가입이 완료되었습니다."),
    LOGIN_ID_AVAILABILITY_FOUND(HttpStatus.OK, "아이디 사용 가능 여부를 조회했습니다."),
    NICKNAME_AVAILABILITY_FOUND(HttpStatus.OK, "닉네임 사용 가능 여부를 조회했습니다."),
    LOGIN_SUCCESS(HttpStatus.OK, "로그인에 성공했습니다."),
    LOGOUT_SUCCESS(HttpStatus.OK, "로그아웃되었습니다."),
    TOKEN_REFRESH_SUCCESS(HttpStatus.OK, "토큰이 재발급되었습니다."),
    EMAIL_CODE_SENT(HttpStatus.OK, "인증코드가 이메일로 발송되었습니다."),
    EMAIL_VERIFIED(HttpStatus.OK, "이메일 인증이 완료되었습니다."),
    PASSWORD_RESET_REQUESTED(HttpStatus.OK, "비밀번호 재설정을 위한 인증코드가 발송되었습니다."),
    PASSWORD_RESET_SUCCESS(HttpStatus.OK, "비밀번호가 재설정되었습니다.");

    private final HttpStatus httpStatus;
    private final String message;
}
