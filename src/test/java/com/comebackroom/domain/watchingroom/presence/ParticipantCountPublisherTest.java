package com.comebackroom.domain.watchingroom.presence;

import com.comebackroom.domain.watchingroom.dto.response.ParticipantCountPayload;
import com.comebackroom.global.websocket.message.RoomMessageSender;
import com.comebackroom.global.websocket.session.RoomSessionRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.Set;

import static com.comebackroom.global.websocket.message.RoomMessageType.PARTICIPANT_COUNT_CHANGED;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.*;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;

@ExtendWith(MockitoExtension.class)
public class ParticipantCountPublisherTest {

    private static final Long ROOM_ID = 1L;
    private static final Long OTHER_ROOM_ID = 2L;

    @Mock
    private RoomSessionRegistry sessionRegistry;
    @Mock
    private RoomPresenceStore presenceStore;
    @Mock
    private RoomMessageSender roomMessageSender;

    private ParticipantCountPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new ParticipantCountPublisher(sessionRegistry, presenceStore, roomMessageSender);
    }

    @Test
    @DisplayName("처음 보는 방은 인원을 전송하고, 인원이 같으면 다시 보내지 않으며, 바뀌면 바뀐 인원을 전송한다")
    void countUnchangedOrChanged_sendsOnlyWhenChanged() {
        // given
        given(sessionRegistry.roomIds()).willReturn(Set.of(ROOM_ID));
        given(presenceStore.countMembersByRoomIds(anyList())).willReturn(
                Map.of(ROOM_ID, 3L),
                Map.of(ROOM_ID, 3L),
                Map.of(ROOM_ID, 4L)
        );

        // when
        publisher.publish();
        publisher.publish();
        publisher.publish();

        // then
        InOrder inOrder = inOrder(roomMessageSender);
        then(roomMessageSender).should(inOrder)
                .sendToRoom(PARTICIPANT_COUNT_CHANGED, ROOM_ID, new ParticipantCountPayload(3));
        then(roomMessageSender).should(inOrder)
                .sendToRoom(PARTICIPANT_COUNT_CHANGED, ROOM_ID, new ParticipantCountPayload(4));
        then(roomMessageSender).shouldHaveNoMoreInteractions();
    }

    @Test
    @DisplayName("이 서버에 접속한 방이 없으면 인원을 세지 않는다")
    void noConnectedRoom_doesNotCount() {
        // given
        given(sessionRegistry.roomIds()).willReturn(Set.of());

        // when
        publisher.publish();

        // then
        then(presenceStore).shouldHaveNoInteractions();
        then(roomMessageSender).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("접속자가 모두 나갔다가 다시 들어온 방은 인원이 같아도 다시 전송한다")
    void roomEmptiedThenRejoined_sendsAgain() {
        // given
        given(sessionRegistry.roomIds()).willReturn(Set.of(ROOM_ID), Set.of(), Set.of(ROOM_ID));
        given(presenceStore.countMembersByRoomIds(anyList())).willReturn(Map.of(ROOM_ID, 3L));

        // when
        publisher.publish();
        publisher.publish();
        publisher.publish();

        // then
        then(roomMessageSender).should(times(2))
                .sendToRoom(PARTICIPANT_COUNT_CHANGED, ROOM_ID, new ParticipantCountPayload(3));
    }

    @Test
    @DisplayName("인원 집계에 실패하면 전송하지 않고, 회복 후에는 마지막으로 보낸 인원과 비교한다")
    void countFails_sendsNothingAndKeepsLastSent() {
        // given
        given(sessionRegistry.roomIds()).willReturn(Set.of(ROOM_ID));
        given(presenceStore.countMembersByRoomIds(anyList()))
                .willReturn(Map.of(ROOM_ID, 3L))
                .willThrow(new IllegalStateException("redis down"))
                .willReturn(Map.of(ROOM_ID, 3L));

        // when
        publisher.publish();
        publisher.publish();
        publisher.publish();

        // then
        // 실패 틱에 기억을 지웠다면 회복 틱에 3명을 다시 보낸다
        then(roomMessageSender).should(times(1))
                .sendToRoom(PARTICIPANT_COUNT_CHANGED, ROOM_ID, new ParticipantCountPayload(3));
        then(roomMessageSender).shouldHaveNoMoreInteractions();
    }

    @Test
    @DisplayName("한 방의 전송에 실패해도 다른 방은 전송하고, 실패한 방은 다음 주기에 다시 전송한다")
    void sendFailsForOneRoom_sendsOthersAndRetriesNextTick() {
        // given
        given(sessionRegistry.roomIds()).willReturn(Set.of(ROOM_ID, OTHER_ROOM_ID));
        given(presenceStore.countMembersByRoomIds(anyList()))
                .willReturn(Map.of(ROOM_ID, 3L, OTHER_ROOM_ID, 5L));
        willThrow(new IllegalStateException("send failed"))
                .willDoNothing()
                .given(roomMessageSender)
                .sendToRoom(eq(PARTICIPANT_COUNT_CHANGED), eq(ROOM_ID), any());
        willDoNothing()
                .given(roomMessageSender)
                .sendToRoom(eq(PARTICIPANT_COUNT_CHANGED), eq(OTHER_ROOM_ID), any());
        // when
        publisher.publish();
        publisher.publish();

        // then
        then(roomMessageSender).should(times(2))
                .sendToRoom(PARTICIPANT_COUNT_CHANGED, ROOM_ID, new ParticipantCountPayload(3));
        then(roomMessageSender).should(times(1))
                .sendToRoom(PARTICIPANT_COUNT_CHANGED, OTHER_ROOM_ID, new ParticipantCountPayload(5));
    }
}