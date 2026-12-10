package com.comebackroom.domain.notification.exception;

import com.comebackroom.global.exception.ErrorCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum NotificationErrorCode implements ErrorCode {

    NOTIFICATION_ALREADY_SUBSCRIBED(HttpStatus.CONFLICT, "이미 알림 신청한 시청방입니다."),
    NOTIFICATION_SUBSCRIPTION_CLOSED(HttpStatus.CONFLICT, "알림 신청 기간이 지난 시청방입니다."),
    NOTIFICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 알림입니다."),
    ;

    private final HttpStatus httpStatus;
    private final String message;
}
