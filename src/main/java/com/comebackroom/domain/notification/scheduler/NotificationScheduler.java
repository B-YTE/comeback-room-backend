package com.comebackroom.domain.notification.scheduler;

import com.comebackroom.domain.notification.service.CreatedNotification;
import com.comebackroom.domain.notification.service.NotificationService;
import com.comebackroom.domain.notification.service.WaitingRoomNotificationService;
import com.comebackroom.domain.notification.sse.NotificationSseService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationScheduler {

    private final NotificationSseService notificationSseService;
    private final WaitingRoomNotificationService waitingRoomNotificationService;
    private final NotificationService notificationService;
    private final Clock clock;

    @Scheduled(fixedRate = 30, timeUnit = TimeUnit.SECONDS)
    public void sendHeartbeat() {
        notificationSseService.sendHeartbeat();
    }

    @Scheduled(fixedDelay = 10, timeUnit = TimeUnit.SECONDS)
    public void sendWaitingRoomOpenedNotifications() {
        LocalDateTime now = LocalDateTime.now(clock);
        for (Long roomId : waitingRoomNotificationService.findRoomIdsToNotify(now)) {
            try {
                List<CreatedNotification> created = waitingRoomNotificationService.createNotifications(roomId, now);
                created.forEach(target -> notificationSseService.sendNotification(target.memberId(), target.notification()));
            } catch (RuntimeException e) {
                log.error("대기방 알림 처리 실패 roomId={}", roomId, e);
            }
        }
    }

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    public void deleteExpiredNotifications() {
        int deletedCount = notificationService.deleteExpiredNotifications();
        log.info("30일 지난 알림 삭제 count={}", deletedCount);
    }
}
