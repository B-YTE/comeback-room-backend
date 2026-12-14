package com.comebackroom.domain.auth.exception;

import com.comebackroom.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum AuthErrorCode implements ErrorCode {

    GOOGLE_LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "Google 로그인에 실패했습니다."),
    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "해당 이메일로 가입된 계정을 찾을 수 없습니다."),
    DUPLICATE_MEMBER(HttpStatus.CONFLICT, "이미 사용 중인 회원 정보입니다."),
    INVALID_CREDENTIALS(
            HttpStatus.UNAUTHORIZED,
            "아이디 또는 비밀번호가 일치하지 않습니다."
    ),
    INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "유효하지 않은 인증 정보입니다."),
    INVALID_REFRESH_TOKEN(
            HttpStatus.UNAUTHORIZED,
            "Refresh Token이 만료되었거나 유효하지 않습니다."
    ),
    DUPLICATE_EMAIL(
            HttpStatus.CONFLICT,
            "이미 가입된 이메일입니다."
    ),
    EMAIL_RESEND_TOO_SOON(
            HttpStatus.TOO_MANY_REQUESTS,
            "인증코드 재요청 대기시간이 지나지 않았습니다."
    ),
    EMAIL_REQUEST_LIMIT_EXCEEDED(
            HttpStatus.TOO_MANY_REQUESTS,
            "인증코드 요청 횟수를 초과했습니다."
    ),
    INVALID_VERIFICATION_CODE(
            HttpStatus.BAD_REQUEST,
            "인증코드가 일치하지 않거나 만료되었습니다."
    ),
    INVALID_ACCOUNT_INFORMATION(
            HttpStatus.BAD_REQUEST,
            "입력한 계정 정보를 확인해주세요."
    ),
    INVALID_PASSWORD_RESET_REQUEST(
            HttpStatus.BAD_REQUEST,
            "인증 정보가 만료되었거나 비밀번호 형식이 올바르지 않습니다."
    );

    private final HttpStatus httpStatus;
    private final String message;
}
