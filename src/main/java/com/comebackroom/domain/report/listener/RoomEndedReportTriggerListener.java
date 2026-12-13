package com.comebackroom.domain.report.listener;

import com.comebackroom.domain.watchingroom.event.RoomEndedEvent;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityProducer;
import com.comebackroom.global.kafka.RoomActivityType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Map;

// 시청방 종료가 커밋되면 리포트 생성을 위해 room-activity에 ROOM_CLOSED를 발행한다
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
@Slf4j
@Component
@RequiredArgsConstructor
public class RoomEndedReportTriggerListener {

    private final RoomActivityProducer roomActivityProducer;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRoomEnded(RoomEndedEvent event) {
        Long roomId = event.roomId();
        try {
            roomActivityProducer.send(
                    RoomActivityMessage.of(roomId, RoomActivityType.ROOM_CLOSED, Map.of()));
            log.info("ROOM_CLOSED 발행 요청 roomId={}", roomId);
        } catch (RuntimeException e) {
            // 종료는 이미 커밋됐으므로 되돌리지 않는다. ReportRecoveryScheduler가 종료 5분 뒤부터 다시 발행한다
            log.error("ROOM_CLOSED 발행 실패, 리포트가 생성되지 않는다. roomId={}", roomId, e);
        }
    }
}
