package com.comebackroom.domain.notification.response;

import com.comebackroom.global.response.SuccessCode;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum NotificationSubscriptionSuccessCode implements SuccessCode {

    NOTIFICATION_SUBSCRIBED(HttpStatus.CREATED, "시청방 알림을 신청했습니다."),
    NOTIFICATION_SUBSCRIPTION_STATUS_RETRIEVED(HttpStatus.OK, "시청방 알림 신청 여부 조회에 성공했습니다."),
    ;

    private final HttpStatus httpStatus;
    private final String message;
}
