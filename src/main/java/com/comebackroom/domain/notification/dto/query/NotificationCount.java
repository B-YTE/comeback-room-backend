package com.comebackroom.domain.notification.dto.query;

public record NotificationCount(
        Long totalCount,
        Long unreadCount
) {
}
