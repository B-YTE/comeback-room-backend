package com.comebackroom.domain.notification.dto.query;

import com.comebackroom.domain.notification.enums.NotificationType;

import java.time.LocalDateTime;

public record NotificationRow(
        Long notificationId,
        Long memberId,
        NotificationType type,
        String title,
        String content,
        String videoTitle,
        String videoThumbnailUrl,
        Boolean isRead,
        LocalDateTime createdAt
) {
}
