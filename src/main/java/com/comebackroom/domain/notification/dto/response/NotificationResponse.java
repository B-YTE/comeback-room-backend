package com.comebackroom.domain.notification.dto.response;

import com.comebackroom.domain.notification.entity.Notification;
import com.comebackroom.domain.notification.enums.NotificationType;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;

import java.time.LocalDateTime;

public record NotificationResponse(
        Long notificationId,
        NotificationType type,
        String title,
        String content,
        Long roomId,
        String videoTitle,
        String thumbnailUrl,
        boolean isRead,
        LocalDateTime createdAt
) {
    public static NotificationResponse from(Notification notification) {
        WatchingRoom room = notification.getRoom();
        Long roomId = (room != null) ? room.getId() : null;
        return of(notification, roomId);
    }

    public static NotificationResponse withoutRoom(Notification notification) {
        return of(notification, null);
    }

    private static NotificationResponse of(Notification notification, Long roomId) {
        return new NotificationResponse(
                notification.getId(),
                notification.getType(),
                notification.getTitle(),
                notification.getContent(),
                roomId,
                notification.getVideoTitle(),
                notification.getVideoThumbnailUrl(),
                notification.getIsRead(),
                notification.getCreatedAt()
        );
    }
}
