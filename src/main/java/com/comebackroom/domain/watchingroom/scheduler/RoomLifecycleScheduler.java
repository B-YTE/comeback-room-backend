package com.comebackroom.domain.watchingroom.scheduler;

import com.comebackroom.domain.watchingroom.presence.RoomPresenceStore;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.domain.watchingroom.service.RoomLifecycleTransitioner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;


// 1초 주기로 시작 및 종료 시각을 기준으로 방 상태를 갱신
// DB의 startAt, endedAt을 기준으로 서버 중단 중 누락된 상태 변경도 다음 틱에서 반영
// 방별 독립 처리로 개별 실패가 다른 방에 영향을 주지 않으며, 실패한 방은 다음 틱에서 재처리
@Slf4j
@Component
@RequiredArgsConstructor
public class RoomLifecycleScheduler {

    private final WatchingRoomRepository roomRepository;
    private final RoomPresenceStore presenceStore;
    private final RoomLifecycleTransitioner transitioner;
    private final Clock clock;

    // Redis 연결 상태 변경 감지를 위한 변수
    private boolean redisFailing = false;


    @Scheduled(
            fixedDelay = 1, timeUnit = TimeUnit.SECONDS,
            scheduler = RoomLifecycleSchedulerConfig.ROOM_LIFECYCLE_SCHEDULER
    )
    public void transitionRooms() {
        LocalDateTime now = LocalDateTime.now(clock);
        startDueRooms(now);
        endDueRooms(now);
    }


    private void startDueRooms(LocalDateTime now) {
        List<Long> roomIds;
        try {
            roomIds = roomRepository.findStartableRoomIds(now);
        } catch (RuntimeException e) {
            log.error("시작 후보 조회 실패", e);
            return;
        }

        for (Long roomId : roomIds) {
            startRoom(roomId, now);
        }
    }

    private void startRoom(Long roomId, LocalDateTime now) {
        Set<Long> memberIds;
        try {
            memberIds = presenceStore.findStartTargetMemberIds(roomId);
        } catch (RuntimeException e) {
            if (!redisFailing) {
                redisFailing = true;
                log.error("시작 대상 조회 실패, 회복될 때까지 시작 처리 보류: roomId={}", roomId, e);
            }
            return;
        }
        if (redisFailing) {
            redisFailing = false;
            log.info("시작 대상 조회 회복");
        }

        try {
            if (transitioner.start(roomId, memberIds, now)) {
                log.info("시청방 시작 처리 roomId={} targets={}", roomId, memberIds.size());
            }
        } catch (RuntimeException e) {
            log.error("시청방 시작 처리 실패, 다음 틱에 재시도: roomId={}", roomId, e);
        }
    }

    private void endDueRooms(LocalDateTime now) {
        List<Long> roomIds;
        try {
            roomIds = roomRepository.findEndableRoomIds(now);
        } catch (RuntimeException e) {
            log.error("종료 후보 조회 실패", e);
            return;
        }

        for (Long roomId : roomIds) {
            try {
                if (transitioner.end(roomId, now)) {
                    log.info("시청방 종료 처리 roomId={}", roomId);
                }
            } catch (RuntimeException e) {
                log.error("시청방 종료 처리 실패, 다음 틱에 재시도: roomId={}", roomId, e);
            }
        }
    }
}
