package com.comebackroom.domain.notification.event;

import com.comebackroom.domain.notification.service.CreatedNotification;

import java.util.List;
import java.util.Objects;

// 삭제 트랜잭션 안에서 저장한 ROOM_DELETED 알림을 커밋 후 SSE 전송 단계로 넘기는 이벤트
public record RoomDeletedNotificationsCreatedEvent(
        Long roomId,
        List<CreatedNotification> notifications
) {
    public RoomDeletedNotificationsCreatedEvent {
        Objects.requireNonNull(roomId, "roomId는 필수입니다.");
        notifications = List.copyOf(notifications);
    }
}
