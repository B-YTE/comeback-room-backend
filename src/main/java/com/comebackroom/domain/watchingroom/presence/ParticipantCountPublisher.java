package com.comebackroom.domain.watchingroom.presence;

import com.comebackroom.domain.watchingroom.dto.response.ParticipantCountPayload;
import com.comebackroom.global.websocket.message.RoomMessageSender;
import com.comebackroom.global.websocket.message.RoomMessageType;
import com.comebackroom.global.websocket.session.RoomSessionRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

// 1초마다 이 서버에 손님이 있는 방들의 인원을 세고, 지난번 보낸 값과 다르면 방에 알린다
@Slf4j
@Component
@RequiredArgsConstructor
public class ParticipantCountPublisher {

    private final RoomSessionRegistry sessionRegistry;
    private final RoomPresenceStore presenceStore;
    private final RoomMessageSender roomMessageSender;

    // Map< roomId, 서버가 마지막으로 보낸 인원 >
    // 전용 스케줄러(스레드 1개)의 publish()만 접근
    private final Map<Long, Long> lastSentCounts = new HashMap<>();

    // 실패 / 회복이 변화하는 순간에만 로그를 남기기 위한 변수
    private boolean redisFailing = false;

    @Scheduled(
            fixedDelay = 1, timeUnit = TimeUnit.SECONDS,
            scheduler = PresenceSchedulerConfig.PARTICIPANT_COUNT_SCHEDULER
    )
    public void publish() {
        Set<Long> roomIds = sessionRegistry.roomIds();

        // 서버에 참여자가 없어진 방(종료, 삭제, 모두 나감)은 기억에서 지운다
        lastSentCounts.keySet().removeIf(roomId -> !roomIds.contains(roomId));

        if (roomIds.isEmpty()) {
            return;
        }

        // Map< roomId, 이번에 Redis에서 새로 센 인원 >
        Map<Long, Long> counts;
        try {
            counts = presenceStore.countMembersByRoomIds(List.copyOf(roomIds));
        } catch (RuntimeException e) {
            if (!redisFailing) {
                redisFailing = true;
                log.error("인원 집계 실패, 회복될 때까지 전송 중단: rooms={}", roomIds.size(), e);
            }
            return;
        }
        if (redisFailing) {
            redisFailing = false;
            log.info("인원 집계 회복");
        }

        for (Long roomId : roomIds) {
            long count = counts.getOrDefault(roomId, 0L);
            Long lastSent = lastSentCounts.get(roomId);

            if (lastSent != null && lastSent == count) {
                continue;
            }

            try {
                roomMessageSender.sendToRoom(
                        RoomMessageType.PARTICIPANT_COUNT_CHANGED, roomId,
                        new ParticipantCountPayload(Math.toIntExact(count))
                );
                lastSentCounts.put(roomId, count);
            } catch (RuntimeException e) {
                log.warn("인원 변경 전송 실패: roomId={}, count={}", roomId, count, e);
            }
        }
    }

}
