package com.comebackroom.domain.report.scheduler;

import com.comebackroom.domain.report.repository.ReportRepository;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityProducer;
import com.comebackroom.global.kafka.RoomActivityType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
@Slf4j
@Component
@RequiredArgsConstructor
public class ReportRecoveryScheduler {

    static final Duration RECOVERY_DELAY = Duration.ofMinutes(5);
    static final int BATCH_SIZE = 50;

    private final ReportRepository reportRepository;
    private final RoomActivityProducer roomActivityProducer;
    private final Clock clock;

    // scheduler 속성을 비워 기본 taskScheduler(scheduled-)에서 실행한다
    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
    public void recoverMissingReports() {
        LocalDateTime threshold = LocalDateTime.now(clock).minus(RECOVERY_DELAY);

        List<Long> roomIds;
        try {
            roomIds = reportRepository.findRoomIdsToRecover(
                    threshold, threshold, PageRequest.of(0, BATCH_SIZE));
        } catch (RuntimeException e) {
            log.error("리포트 복구 대상 조회 실패", e);
            return;
        }

        for (Long roomId : roomIds) {
            try {
                roomActivityProducer.send(
                        RoomActivityMessage.of(roomId, RoomActivityType.ROOM_CLOSED, Map.of()));
                log.info("리포트 복구: ROOM_CLOSED 재발행 요청 roomId={}", roomId);
            } catch (RuntimeException e) {
                log.error("리포트 복구 발행 실패, 다음 주기에 다시 시도 roomId={}", roomId, e);
                return;
            }
        }
    }
}
