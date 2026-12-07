package com.comebackroom.domain.notification.dto.response;

import com.comebackroom.domain.notification.dto.query.NotificationCount;
import com.comebackroom.domain.notification.entity.Notification;

import java.util.List;

public record NotificationListResponse(
        List<NotificationResponse> notifications,
        long unreadCount,
        int page,
        int size,
        int totalPages,
        boolean hasNext
) {
    public static NotificationListResponse of(List<Notification> notifications,
                                              NotificationCount count, int page, int size) {
        List<NotificationResponse> responses = notifications.stream()
                .map(NotificationResponse::from)
                .toList();

        int totalPages = (int) Math.ceilDiv(count.totalCount(), size);
        boolean hasNext = page + 1 < totalPages;

        return new NotificationListResponse(
                responses, count.unreadCount(), page, size, totalPages, hasNext);
    }
}
