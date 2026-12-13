package com.comebackroom.domain.watchingroom.service;

import com.comebackroom.domain.watchingroom.event.RoomEndedEvent;
import com.comebackroom.domain.watchingroom.event.RoomStartedEvent;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.LocalDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

@ExtendWith(MockitoExtension.class)
public class RoomLifecycleTransitionerTest {

    private static final Long ROOM_ID = 1L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 13, 22, 0);

    @Mock
    private WatchingRoomRepository watchingRoomRepository;
    @Mock
    private RoomParticipantRepository roomParticipantRepository;
    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private RoomLifecycleTransitioner transitioner;

    @Test
    @DisplayName("시작 처리하면 방에 있던 회원을 기록하고 시작 이벤트를 발행한다")
    void start_recordsMembersAndPublishesEvent() {
        // given
        Set<Long> memberIds = Set.of(10L, 20L);
        given(watchingRoomRepository.markLive(ROOM_ID, NOW)).willReturn(1);

        // when
        boolean started = transitioner.start(ROOM_ID, memberIds, NOW);

        // then
        assertThat(started).isTrue();
        then(roomParticipantRepository).should().insertIgnoringExisting(ROOM_ID, memberIds, NOW);
        then(eventPublisher).should().publishEvent(new RoomStartedEvent(ROOM_ID));
    }

    @Test
    @DisplayName("이미 처리됐거나 삭제된 방이면 기록도 이벤트도 없이 false를 돌려준다")
    void start_doesNothingWhenNotChanged() {
        // given
        given(watchingRoomRepository.markLive(ROOM_ID, NOW)).willReturn(0);

        // when
        boolean started = transitioner.start(ROOM_ID, Set.of(10L), NOW);

        // then
        assertThat(started).isFalse();
        then(roomParticipantRepository).shouldHaveNoInteractions();
        then(eventPublisher).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("방에 아무도 없으면 기록 쿼리를 부르지 않고 시작 이벤트만 발행한다")
    void start_skipsRecordingWhenNoMembers() {
        // given
        given(watchingRoomRepository.markLive(ROOM_ID, NOW)).willReturn(1);

        // when
        boolean started = transitioner.start(ROOM_ID, Set.of(), NOW);

        // then
        assertThat(started).isTrue();
        then(roomParticipantRepository).shouldHaveNoInteractions();
        then(eventPublisher).should().publishEvent(new RoomStartedEvent(ROOM_ID));
    }

    @Test
    @DisplayName("종료 처리하면 종료 이벤트를 발행한다")
    void end_publishesEvent() {
        // given
        given(watchingRoomRepository.markEnded(ROOM_ID, NOW)).willReturn(1);

        // when
        boolean ended = transitioner.end(ROOM_ID, NOW);

        // then
        assertThat(ended).isTrue();
        then(eventPublisher).should().publishEvent(new RoomEndedEvent(ROOM_ID));
    }

    @Test
    @DisplayName("이미 종료 처리된 방이면 이벤트 없이 false를 돌려준다")
    void end_doesNothingWhenNotChanged() {
        // given
        given(watchingRoomRepository.markEnded(ROOM_ID, NOW)).willReturn(0);

        // when
        boolean ended = transitioner.end(ROOM_ID, NOW);

        // then
        assertThat(ended).isFalse();
        then(eventPublisher).shouldHaveNoInteractions();
    }
}