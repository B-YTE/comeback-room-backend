package com.comebackroom.domain.watchingroom.presence;

import com.comebackroom.global.websocket.session.RoomSessionRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

// 방이 끝났을 때(삭제, 종료) 잠시 뒤에 그 방의 연결을 모두 닫고 접속 기록 정리
@Slf4j
@Component
public class RoomConnectionCloser {

    // 비동기 처리 중 메시지 유실을 방지하기 위해 유예를 둠
    static final Duration CLOSE_GRACE = Duration.ofSeconds(3);
    private static final CloseStatus CLOSE_STATUS = CloseStatus.NORMAL;

    private final RoomSessionRegistry sessionRegistry;
    private final RoomPresenceStore presenceStore;
    private final TaskScheduler presenceTaskScheduler;

    public RoomConnectionCloser(
            RoomSessionRegistry sessionRegistry,
            RoomPresenceStore presenceStore,
            @Qualifier(PresenceSchedulerConfig.PRESENCE_SCHEDULER) TaskScheduler presenceTaskScheduler
    ) {
        this.sessionRegistry = sessionRegistry;
        this.presenceStore = presenceStore;
        this.presenceTaskScheduler = presenceTaskScheduler;
    }


    public void closeAfterGrace(Long roomId) {
        Objects.requireNonNull(roomId, "roomId는 null일 수 없습니다.");

        try {
            Instant runAt = presenceTaskScheduler.getClock().instant().plus(CLOSE_GRACE);
            presenceTaskScheduler.schedule(() -> closeAndClear(roomId), runAt);
        } catch (RuntimeException e) {
            log.error("방 연결 정리 예약 실패: roomId={}", roomId, e);
        }
    }

    private void closeAndClear(Long roomId) {
        try {
            int closed = sessionRegistry.closeRoom(roomId, CLOSE_STATUS);
            log.info("방 연결을 닫았습니다: roomId={}, closed={}", roomId, closed);
        } catch (RuntimeException e) {
            log.error("방 연결 닫기 실패: roomId={}", roomId, e);
        }

        try {
            presenceStore.clearRoom(roomId);
        } catch (RuntimeException e) {
            log.error("방 접속 기록 정리 실패: roomId={}", roomId, e);
        }
    }


}
