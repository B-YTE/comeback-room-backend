package com.comebackroom.domain.report.handler;

import com.comebackroom.domain.report.service.ReportGenerationService;
import com.comebackroom.global.kafka.RoomActivityHandler;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
@Slf4j
@Component
@RequiredArgsConstructor
public class RoomClosedActivityHandler implements RoomActivityHandler {

    private final ReportGenerationService reportGenerationService;

    @Override
    public RoomActivityType supportedType() {
        return RoomActivityType.ROOM_CLOSED;
    }

    @Override
    public void handle(RoomActivityMessage message) {
        Long roomId = message.roomId();
        if (roomId == null) {
            // 형식 오류 → 재시도 없이 DLT
            throw new IllegalArgumentException(
                    "roomId가 없는 ROOM_CLOSED 메시지입니다. messageId=" + message.messageId());
        }

        // 1. GENERATING 저장, 또는 다시 집계할지 판단
        if (!reportGenerationService.start(roomId)) {
            return;
        }

        // 2. 집계 → COMPLETED
        try {
            reportGenerationService.complete(roomId);
            log.info("리포트 생성 완료 roomId={}, messageId={}", roomId, message.messageId());
        } catch (RuntimeException e) {
            // 3. FAILED로 기록하고 다시 던진다 → 에러 핸들러가 재시도하고, 끝까지 실패하면 DLT로 보낸다
            markFailed(roomId, e);
            throw e;
        }
    }

    private void markFailed(Long roomId, RuntimeException cause) {
        try {
            reportGenerationService.fail(roomId);
            log.warn("리포트 집계 실패, FAILED로 기록하고 에러 핸들러에 넘깁니다. roomId={}, cause={}",
                    roomId, cause.toString());
        } catch (RuntimeException failError) {
            cause.addSuppressed(failError); // FAILED 기록 실패가 원래 원인을 가리지 않게 한다
        }
    }
}
