package com.comebackroom.domain.notification.response;

import com.comebackroom.global.response.SuccessCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum NotificationSuccessCode implements SuccessCode {

    NOTIFICATION_LIST_RETRIEVED(HttpStatus.OK, "알림 목록이 성공적으로 조회되었습니다."),
    NOTIFICATION_READ(HttpStatus.OK, "알림을 읽음 처리했습니다."),
    ALL_NOTIFICATIONS_READ(HttpStatus.OK, "모든 알림을 읽음 처리했습니다."),
    ;

    private final HttpStatus httpStatus;
    private final String message;
}
