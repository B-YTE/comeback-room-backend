package com.comebackroom.domain.watchingroom.presence;

import com.comebackroom.global.websocket.session.RoomSessionRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.web.socket.CloseStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

@ExtendWith(MockitoExtension.class)
public class RoomConnectionCloserTest {

    private static final Instant NOW = Instant.parse("2026-12-09T12:00:00Z");
    private static final Long ROOM_ID = 1L;

    @Mock
    private RoomSessionRegistry sessionRegistry;
    @Mock
    private RoomPresenceStore presenceStore;
    @Mock
    private TaskScheduler presenceTaskScheduler;

    private RoomConnectionCloser closer;

    @BeforeEach
    void setUp() {
        closer = new RoomConnectionCloser(sessionRegistry, presenceStore, presenceTaskScheduler);
        given(presenceTaskScheduler.getClock()).willReturn(Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("방 연결 정리는 유예 시간 뒤로 예약하고, 그 시각이 되면 연결을 닫고 접속 기록을 지운다")
    void closeAfterGrace_schedulesAfterGraceThenClosesAndClears() {
        // when
        closer.closeAfterGrace(ROOM_ID);

        // then
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        ArgumentCaptor<Instant> runAt = ArgumentCaptor.forClass(Instant.class);
        then(presenceTaskScheduler).should().schedule(task.capture(), runAt.capture());
        assertThat(runAt.getValue()).isEqualTo(NOW.plus(RoomConnectionCloser.CLOSE_GRACE));
        then(sessionRegistry).shouldHaveNoInteractions();
        then(presenceStore).shouldHaveNoInteractions();

        // when
        task.getValue().run();

        // then
        then(sessionRegistry).should().closeRoom(ROOM_ID, CloseStatus.NORMAL);
        then(presenceStore).should().clearRoom(ROOM_ID);
    }

    @Test
    @DisplayName("연결 닫기에 실패해도 접속 기록은 지운다")
    void closeFails_stillClearsPresence() {
        // given
        given(sessionRegistry.closeRoom(eq(ROOM_ID), any(CloseStatus.class)))
                .willThrow(new IllegalStateException("close failed"));
        closer.closeAfterGrace(ROOM_ID);
        Runnable task = scheduledTask();

        // when & then
        assertThatCode(task::run).doesNotThrowAnyException();
        then(presenceStore).should().clearRoom(ROOM_ID);
    }

    // === given ===

    private Runnable scheduledTask() {
        ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
        then(presenceTaskScheduler).should().schedule(task.capture(), any(Instant.class));
        return task.getValue();
    }
}