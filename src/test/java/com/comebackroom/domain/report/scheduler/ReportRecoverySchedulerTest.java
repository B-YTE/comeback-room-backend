package com.comebackroom.domain.report.scheduler;

import com.comebackroom.domain.report.repository.ReportRepository;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityProducer;
import com.comebackroom.global.kafka.RoomActivityType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.domain.PageRequest;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("리포트 누락 복구 스케줄러")
class ReportRecoverySchedulerTest {

    // 2026-12-14 12:00 (Asia/Seoul)에 멈춘 시계 → 기준 시각은 11:55
    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-12-14T03:00:00Z"), ZoneId.of("Asia/Seoul"));
    private static final LocalDateTime THRESHOLD = LocalDateTime.of(2026, 12, 14, 11, 55);
    private static final PageRequest FIRST_BATCH = PageRequest.of(0, ReportRecoveryScheduler.BATCH_SIZE);

    @Mock
    private ReportRepository reportRepository;

    @Mock
    private RoomActivityProducer roomActivityProducer;

    private ReportRecoveryScheduler scheduler;

    @BeforeEach
    void setUp() {
        // Clock은 가짜가 아니라 고정된 진짜 객체라서 @InjectMocks 대신 생성자로 직접 만든다
        scheduler = new ReportRecoveryScheduler(reportRepository, roomActivityProducer, FIXED_CLOCK);
    }

    @Test
    @DisplayName("now - 5분을 기준으로 대상을 조회하고 방마다 ROOM_CLOSED를 발행한다")
    void publishesRoomClosedForEachTarget() {
        // given
        given(reportRepository.findRoomIdsToRecover(THRESHOLD, THRESHOLD, FIRST_BATCH))
                .willReturn(List.of(21L, 24L));

        // when
        scheduler.recoverMissingReports();

        // then: send에 넘어간 메시지를 모두 붙잡아 순서와 종류를 확인한다
        ArgumentCaptor<RoomActivityMessage> captor = ArgumentCaptor.forClass(RoomActivityMessage.class);
        verify(roomActivityProducer, times(2)).send(captor.capture());
        assertThat(captor.getAllValues())
                .extracting(RoomActivityMessage::roomId, RoomActivityMessage::type)
                .containsExactly(
                        tuple(21L, RoomActivityType.ROOM_CLOSED),
                        tuple(24L, RoomActivityType.ROOM_CLOSED));
    }

    @Test
    @DisplayName("발행이 실패하면 이번 주기의 나머지 방은 보내지 않고 예외도 던지지 않는다")
    void stopsAtFirstPublishFailure() {
        // given: 24번 방을 보낼 때만 Kafka 예외가 난다
        given(reportRepository.findRoomIdsToRecover(THRESHOLD, THRESHOLD, FIRST_BATCH))
                .willReturn(List.of(21L, 24L, 25L));
        willAnswer(invocation -> {
            RoomActivityMessage message = invocation.getArgument(0);
            if (message.roomId().equals(24L)) {
                throw new IllegalStateException("테스트용 발행 실패");
            }
            return null;
        }).given(roomActivityProducer).send(any());

        // when & then
        assertThatCode(() -> scheduler.recoverMissingReports()).doesNotThrowAnyException();

        ArgumentCaptor<RoomActivityMessage> captor = ArgumentCaptor.forClass(RoomActivityMessage.class);
        verify(roomActivityProducer, times(2)).send(captor.capture());
        assertThat(captor.getAllValues())
                .extracting(RoomActivityMessage::roomId)
                .containsExactly(21L, 24L); // 25번은 시도하지 않는다
    }

    @Test
    @DisplayName("대상 조회가 실패하면 아무것도 발행하지 않고 예외도 던지지 않는다")
    void skipsPublishingWhenQueryFails() {
        // given
        given(reportRepository.findRoomIdsToRecover(THRESHOLD, THRESHOLD, FIRST_BATCH))
                .willThrow(new DataAccessResourceFailureException("테스트용 DB 장애"));

        // when & then
        assertThatCode(() -> scheduler.recoverMissingReports()).doesNotThrowAnyException();
        verify(roomActivityProducer, never()).send(any());
    }
}