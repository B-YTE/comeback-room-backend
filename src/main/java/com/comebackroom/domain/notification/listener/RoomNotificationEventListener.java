package com.comebackroom.domain.notification.listener;

import com.comebackroom.domain.notification.event.RoomDeletedNotificationsCreatedEvent;
import com.comebackroom.domain.notification.service.CreatedNotification;
import com.comebackroom.domain.notification.service.RoomNotificationService;
import com.comebackroom.domain.notification.sse.NotificationSseService;
import com.comebackroom.domain.watchingroom.event.RoomDeletedEvent;
import com.comebackroom.domain.watchingroom.event.RoomStartedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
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
    private final ApplicationEventPublisher eventPublisher;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void handleRoomStarted(RoomStartedEvent event) {
        try {
            send(roomNotificationService.createRoomStartedNotifications(event.roomId()));
        } catch (RuntimeException e) {
            log.error("라이브 시작 알림 처리 실패 roomId={}", event.roomId(), e);
        }
    }

    // 1단계: 발행한 스레드에서 바로. 삭제 트랜잭션 안에서 실행된다
    @EventListener
    public void handleRoomDeleted(RoomDeletedEvent event) {
        List<CreatedNotification> createdNotifications =
                roomNotificationService.createRoomDeletedNotifications(event);
        if (createdNotifications.isEmpty()) {
            return;
        }
        eventPublisher.publishEvent(
                new RoomDeletedNotificationsCreatedEvent(event.roomId(), createdNotifications));
    }

    // 2단계: 삭제 트랜잭션이 커밋된 뒤에만 실행된다
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void sendRoomDeletedNotifications(RoomDeletedNotificationsCreatedEvent event) {
        try {
            send(event.notifications());
        } catch (RuntimeException e) {
            log.error("시청방 삭제 알림 전송 실패 roomId={}", event.roomId(), e);
        }
    }

    private void send(List<CreatedNotification> createdNotifications) {
        for (CreatedNotification created : createdNotifications) {
            notificationSseService.sendNotification(created.memberId(), created.notification());
        }
    }
}
