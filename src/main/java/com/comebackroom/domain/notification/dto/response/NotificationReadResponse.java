package com.comebackroom.domain.notification.dto.response;

public record NotificationReadResponse(
        Long notificationId,
        boolean isRead
) {
}
