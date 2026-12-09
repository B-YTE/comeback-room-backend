package com.comebackroom.domain.notification.sse;

import com.comebackroom.domain.notification.dto.response.NotificationResponse;
import com.comebackroom.domain.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter.SseEventBuilder;

import java.io.IOException;
import java.time.Duration;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationSseService {

    private static final long TIMEOUT_MILLIS = Duration.ofMinutes(60).toMillis();

    private final SseEmitterStore emitterStore;
    private final NotificationService notificationService;

    public SseEmitter connect(Long memberId, Long lastEventId) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MILLIS);
        emitter.onCompletion(() -> emitterStore.remove(memberId, emitter));
        emitter.onTimeout(emitter::complete);
        emitter.onError(e -> emitterStore.remove(memberId, emitter));

        emitterStore.save(memberId, emitter);
        try {
            send(memberId, emitter, SseEmitter.event().name("connect").data("connected"));
            if (lastEventId != null) {
                notificationService.getNotificationsAfter(memberId, lastEventId)
                        .forEach(notification -> send(memberId, emitter, notificationEvent(notification)));
            }
        } catch (RuntimeException e) {
            emitterStore.remove(memberId, emitter);
            throw e;
        }
        return emitter;
    }

    // 한 회원의 모든 탭에 알림 1개를 보낸다
    public void sendNotification(Long memberId, NotificationResponse notification) {
        for (SseEmitter emitter : emitterStore.findByMemberId(memberId)) {
            send(memberId, emitter, notificationEvent(notification));
        }
    }

    public void sendHeartbeat() {
        emitterStore.forEach((memberId, emitter) ->
                send(memberId, emitter, SseEmitter.event().name("heartbeat").data("ping")));
    }

    private SseEventBuilder notificationEvent(NotificationResponse notification) {
        return SseEmitter.event()
                .id(String.valueOf(notification.notificationId()))
                .name("notification")
                .data(notification);
    }

    // 실패해도 예외를 밖으로 던지지 않는다 -> 한 연결이 끊겨 있어도 다음 연결에 계속 보낸다
    private void send(Long memberId, SseEmitter emitter, SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException e) {
            emitterStore.remove(memberId, emitter);
            log.debug("SSE 전송 실패로 연결 제거 memberId={} reason={}", memberId, e.getMessage());
        }
    }
}
