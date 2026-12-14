package com.comebackroom.domain.member.response;

import com.comebackroom.global.response.SuccessCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ProfileSuccessCode implements SuccessCode {

    PROFILE_FOUND(HttpStatus.OK, "프로필 조회에 성공했습니다."),
    NICKNAME_UPDATED(HttpStatus.OK, "닉네임이 수정되었습니다."),
    PRESIGNED_URL_CREATED(HttpStatus.OK, "프로필 이미지 업로드 URL이 발급되었습니다."),
    PROFILE_IMAGE_UPDATED(HttpStatus.OK, "프로필 이미지가 수정되었습니다.");

    private final HttpStatus httpStatus;
    private final String message;
}
