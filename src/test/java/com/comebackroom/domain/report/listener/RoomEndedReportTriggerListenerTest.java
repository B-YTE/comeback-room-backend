package com.comebackroom.domain.report.listener;

import com.comebackroom.domain.watchingroom.event.RoomEndedEvent;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityProducer;
import com.comebackroom.global.kafka.RoomActivityType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("시청방 종료 → ROOM_CLOSED 발행 리스너")
class RoomEndedReportTriggerListenerTest {

    private static final Long ROOM_ID = 42L;

    @Mock
    private RoomActivityProducer roomActivityProducer;

    @InjectMocks
    private RoomEndedReportTriggerListener listener;

    @Test
    @DisplayName("종료된 방 번호로 빈 payload의 ROOM_CLOSED를 발행한다")
    void onRoomEnded_publishesRoomClosed() {
        // when
        listener.onRoomEnded(new RoomEndedEvent(ROOM_ID));

        // then: send에 넘어간 메시지를 붙잡아 내용을 확인한다
        ArgumentCaptor<RoomActivityMessage> captor = ArgumentCaptor.forClass(RoomActivityMessage.class);
        verify(roomActivityProducer).send(captor.capture());

        RoomActivityMessage sent = captor.getValue();
        assertThat(sent.roomId()).isEqualTo(ROOM_ID);
        assertThat(sent.type()).isEqualTo(RoomActivityType.ROOM_CLOSED);
        assertThat(sent.messageId()).isNotBlank();
        assertThat(sent.payload()).isEmpty();
    }

    @Test
    @DisplayName("발행이 실패해도 예외를 밖으로 던지지 않는다 (방 종료는 이미 커밋됨)")
    void onRoomEnded_swallowsPublishFailure() {
        // given
        willThrow(new IllegalStateException("테스트용 발행 실패"))
                .given(roomActivityProducer).send(any());

        // when & then
        assertThatCode(() -> listener.onRoomEnded(new RoomEndedEvent(ROOM_ID)))
                .doesNotThrowAnyException();
    }
}