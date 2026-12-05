package com.comebackroom.domain.notification.response;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum NotificationSuccessCode {

    NOTIFICATION_LIST_RETRIEVED(HttpStatus.OK, "알림 목록이 성공적으로 조회되었습니다."),
    ;

    private final HttpStatus httpStatus;
    private final String message;
}
