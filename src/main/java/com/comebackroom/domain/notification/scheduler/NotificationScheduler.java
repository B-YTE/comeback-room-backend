package com.comebackroom.domain.notification.scheduler;

import com.comebackroom.domain.notification.sse.NotificationSseService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
public class NotificationScheduler {

    private final NotificationSseService notificationSseService;

    @Scheduled(fixedRate = 30, timeUnit = TimeUnit.SECONDS)
    public void sendHeartbeat() {
        notificationSseService.sendHeartbeat();;
    }
}
