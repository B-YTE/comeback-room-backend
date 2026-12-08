package com.comebackroom.domain.notification.listener;

import com.comebackroom.domain.notification.service.CreatedNotification;
import com.comebackroom.domain.notification.service.RoomNotificationService;
import com.comebackroom.domain.notification.sse.NotificationSseService;
import com.comebackroom.domain.watchingroom.event.RoomDeletedEvent;
import com.comebackroom.domain.watchingroom.event.RoomStartedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class RoomNotificationEventListener {

    private final RoomNotificationService roomNotificationService;
    private final NotificationSseService notificationSseService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleRoomStarted(RoomStartedEvent event) {
        try {
            send(roomNotificationService.createRoomStartedNotifications(event.roomId()));
        } catch (RuntimeException e) {
            log.error("라이브 시작 알림 처리 실패 roomId={}", event.roomId(), e);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleRoomDeleted(RoomDeletedEvent event) {
        try {
            send(roomNotificationService.createRoomDeletedNotifications(event.roomId()));
        } catch (RuntimeException e) {
            log.error("시청방 삭제 알림 처리 실패 roomId={}", event.roomId(), e);
        }
    }

    private void send(List<CreatedNotification> createdNotifications) {
        for (CreatedNotification created : createdNotifications) {
            notificationSseService.sendNotification(created.memberId(), created.notification());
        }
    }
}
