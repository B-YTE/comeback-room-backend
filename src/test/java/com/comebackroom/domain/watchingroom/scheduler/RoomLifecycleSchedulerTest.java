package com.comebackroom.domain.watchingroom.scheduler;

import com.comebackroom.domain.watchingroom.presence.RoomPresenceStore;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.domain.watchingroom.service.RoomLifecycleTransitioner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.RedisConnectionFailureException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

@ExtendWith(MockitoExtension.class)
public class RoomLifecycleSchedulerTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 13, 22, 0);
    private static final Long ROOM_A = 1L;
    private static final Long ROOM_B = 2L;

    @Mock
    private WatchingRoomRepository watchingRoomRepository;
    @Mock
    private RoomPresenceStore presenceStore;
    @Mock
    private RoomLifecycleTransitioner transitioner;

    private RoomLifecycleScheduler scheduler;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
        scheduler = new RoomLifecycleScheduler(watchingRoomRepository, presenceStore, transitioner, clock);
    }

    @Test
    @DisplayName("시작 후보마다 시작 대상 회원을 읽어 시작 처리한다")
    void tick_startsEachStartableRoomWithItsMembers() {
        // given
        given(watchingRoomRepository.findStartableRoomIds(NOW)).willReturn(List.of(ROOM_A, ROOM_B));
        given(presenceStore.findStartTargetMemberIds(ROOM_A)).willReturn(Set.of(10L));
        given(presenceStore.findStartTargetMemberIds(ROOM_B)).willReturn(Set.of());
        given(watchingRoomRepository.findEndableRoomIds(NOW)).willReturn(List.of());

        // when
        scheduler.transitionRooms();

        // then
        then(transitioner).should().start(ROOM_A, Set.of(10L), NOW);
        then(transitioner).should().start(ROOM_B, Set.of(), NOW);
    }

    @Test
    @DisplayName("한 방의 시작 대상 조회가 실패하면 그 방은 건너뛰고 다른 방은 시작 처리한다")
    void tick_skipsRoomWhenRedisReadFails() {
        // given
        given(watchingRoomRepository.findStartableRoomIds(NOW)).willReturn(List.of(ROOM_A, ROOM_B));
        given(presenceStore.findStartTargetMemberIds(ROOM_A))
                .willThrow(new RedisConnectionFailureException("redis down"));
        given(presenceStore.findStartTargetMemberIds(ROOM_B)).willReturn(Set.of(20L));
        given(watchingRoomRepository.findEndableRoomIds(NOW)).willReturn(List.of());

        // when
        scheduler.transitionRooms();

        // then
        then(transitioner).should(never()).start(ROOM_A, Set.of(), NOW);
        then(transitioner).should().start(ROOM_B, Set.of(20L), NOW);
    }

    @Test
    @DisplayName("한 방의 시작 처리가 실패해도 다른 방은 시작 처리한다")
    void tick_continuesWhenOneRoomStartFails() {
        // given
        given(watchingRoomRepository.findStartableRoomIds(NOW)).willReturn(List.of(ROOM_A, ROOM_B));
        given(presenceStore.findStartTargetMemberIds(anyLong())).willReturn(Set.of());
        given(transitioner.start(ROOM_A, Set.of(), NOW))
                .willThrow(new DataAccessResourceFailureException("db error"));
        given(watchingRoomRepository.findEndableRoomIds(NOW)).willReturn(List.of());

        // when
        scheduler.transitionRooms();

        // then
        then(transitioner).should().start(ROOM_B, Set.of(), NOW);
    }

    @Test
    @DisplayName("종료 후보마다 종료 처리하고, 한 방이 실패해도 다른 방은 종료 처리한다")
    void tick_endsEachEndableRoomAndContinuesOnFailure() {
        // given
        given(watchingRoomRepository.findStartableRoomIds(NOW)).willReturn(List.of());
        given(watchingRoomRepository.findEndableRoomIds(NOW)).willReturn(List.of(ROOM_A, ROOM_B));
        given(transitioner.end(ROOM_A, NOW)).willThrow(new DataAccessResourceFailureException("db error"));

        // when
        scheduler.transitionRooms();

        // then
        then(transitioner).should().end(ROOM_B, NOW);
    }

    @Test
    @DisplayName("시작 후보 조회가 실패해도 예외를 밖으로 던지지 않고 종료 처리는 진행한다")
    void tick_continuesToEndWhenStartCandidateQueryFails() {
        // given
        given(watchingRoomRepository.findStartableRoomIds(NOW))
                .willThrow(new DataAccessResourceFailureException("db error"));
        given(watchingRoomRepository.findEndableRoomIds(NOW)).willReturn(List.of(ROOM_A));

        // when & then
        assertThatCode(() -> scheduler.transitionRooms()).doesNotThrowAnyException();
        then(transitioner).should(never()).start(anyLong(), any(), any());
        then(transitioner).should().end(ROOM_A, NOW);
    }
}