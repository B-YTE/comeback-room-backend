package com.comebackroom.domain.chat.service;

import com.comebackroom.domain.chat.dto.query.ChatRow;
import com.comebackroom.domain.chat.dto.response.ChatListResponse;
import com.comebackroom.domain.chat.dto.response.ChatMessageResponse;
import com.comebackroom.domain.chat.repository.ChatRepository;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.exception.WatchingRoomErrorCode;
import com.comebackroom.domain.watchingroom.presence.RoomPresenceStore;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.config.TimeZoneConfig;
import com.comebackroom.global.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("채팅 조회 서비스")
class ChatQueryServiceTest {

    private static final Long ROOM_ID = 15L;
    private static final Long HOST_ID = 1000L;
    private static final Long MEMBER_ID = 2000L;
    private static final int SIZE = 2;

    private static final Instant NOW = Instant.parse("2026-12-12T12:00:00Z");
    private static final LocalDateTime SCHEDULED_START = LocalDateTime.of(2026, 12, 12, 21, 10);
    private static final LocalDateTime LIVE_START = LocalDateTime.of(2026, 12, 12, 20, 59);
    private static final LocalDateTime ENDED_START = LocalDateTime.of(2026, 12, 12, 20, 0);

    @Mock private ChatRepository chatRepository;
    @Mock private WatchingRoomRepository watchingRoomRepository;
    @Mock private RoomParticipantRepository roomParticipantRepository;
    @Mock private RoomPresenceStore presenceStore;

    private ChatQueryService chatQueryService;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(NOW, TimeZoneConfig.APPLICATION_ZONE_ID);
        chatQueryService = new ChatQueryService(
                chatRepository, watchingRoomRepository, roomParticipantRepository, presenceStore, fixedClock);
    }

    @Test
    @DisplayName("진행 중인 방에 참가한 회원은 조회하고, 첫 페이지는 커서 0으로 size+1개를 요청한다")
    void getChats_liveRoomParticipant_firstPage() {
        // given
        givenRoom(LIVE_START, true);
        given(roomParticipantRepository.existsByRoomIdAndMemberId(ROOM_ID, MEMBER_ID)).willReturn(true);
        given(chatRepository.findPageAfter(ROOM_ID, 0L, PageRequest.of(0, SIZE + 1)))
                .willReturn(List.of(row(113L, MEMBER_ID), row(118L, HOST_ID), row(121L, MEMBER_ID)));

        // when
        ChatListResponse response = chatQueryService.getChats(ROOM_ID, MEMBER_ID, null, SIZE);

        // then
        assertThat(response.messages()).extracting(ChatMessageResponse::chatId)
                .containsExactly(113L, 118L);
        assertThat(response.messages()).extracting(message -> message.sender().isHost())
                .containsExactly(false, true);
        assertThat(response.hasNext()).isTrue();
        assertThat(response.nextCursor()).isEqualTo(118L);

        verify(presenceStore, never()).isConnectedOrReserved(any(), any());
    }

    @Test
    @DisplayName("커서를 넘기면 그 chatId 다음부터 조회한다")
    void getChats_withCursor() {
        // given
        givenRoom(LIVE_START, true);
        given(roomParticipantRepository.existsByRoomIdAndMemberId(ROOM_ID, MEMBER_ID)).willReturn(true);
        given(chatRepository.findPageAfter(ROOM_ID, 118L, PageRequest.of(0, SIZE + 1)))
                .willReturn(List.of(row(121L, MEMBER_ID)));

        // when
        ChatListResponse response = chatQueryService.getChats(ROOM_ID, MEMBER_ID, 118L, SIZE);

        // then
        assertThat(response.messages()).extracting(ChatMessageResponse::chatId)
                .containsExactly(121L);
        assertThat(response.hasNext()).isFalse();
        assertThat(response.nextCursor()).isNull();
    }

    @Test
    @DisplayName("방장은 참여 기록과 입장 여부를 확인하지 않고 조회한다")
    void getChats_hostSkipsParticipantCheck() {
        // given: 진행 중인 비공개방
        givenRoom(LIVE_START, false);
        given(chatRepository.findPageAfter(ROOM_ID, 0L, PageRequest.of(0, SIZE + 1)))
                .willReturn(List.of());

        // when
        ChatListResponse response = chatQueryService.getChats(ROOM_ID, HOST_ID, null, SIZE);

        // then
        assertThat(response.messages()).isEmpty();
        verify(roomParticipantRepository, never()).existsByRoomIdAndMemberId(any(), any());
    }

    @Test
    @DisplayName("진행 중인 방에 시청 기록도 없고 입장해 있지도 않은 회원은 WATCHING_ROOM_NOT_JOINED 예외가 발생하고 채팅을 조회하지 않는다")
    void getChats_liveRoomNotJoined() {
        // given
        givenRoom(LIVE_START, true);
        given(roomParticipantRepository.existsByRoomIdAndMemberId(ROOM_ID, MEMBER_ID)).willReturn(false);
        given(presenceStore.isConnectedOrReserved(ROOM_ID, MEMBER_ID)).willReturn(false);

        // when & then
        assertThatThrownBy(() -> chatQueryService.getChats(ROOM_ID, MEMBER_ID, null, SIZE))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", WatchingRoomErrorCode.WATCHING_ROOM_NOT_JOINED);
        verify(chatRepository, never()).findPageAfter(any(), anyLong(), any());
    }

    @Test
    @DisplayName("진행 예정인 방은 공개방이어도 입장해 있지 않은 회원이 조회할 수 없다")
    void getChats_scheduledPublicRoomNotJoined() {
        // given: 대기방에 들어오지 않았거나, 나간 뒤 다시 참가하지 않음
        givenRoom(SCHEDULED_START, true);
        given(roomParticipantRepository.existsByRoomIdAndMemberId(ROOM_ID, MEMBER_ID)).willReturn(false);
        given(presenceStore.isConnectedOrReserved(ROOM_ID, MEMBER_ID)).willReturn(false);

        // when & then
        assertThatThrownBy(() -> chatQueryService.getChats(ROOM_ID, MEMBER_ID, null, SIZE))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", WatchingRoomErrorCode.WATCHING_ROOM_NOT_JOINED);
        verify(chatRepository, never()).findPageAfter(any(), anyLong(), any());
    }

    @ParameterizedTest(name = "공개방={0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("진행 예정인 방에 입장해 있는 회원(접속 또는 예약)은 시청 기록이 없어도 조회한다")
    void getChats_scheduledRoomEnteredMember(boolean isPublic) {
        // given: 대기 중이라 시청 기록은 없고, Redis에는 입장해 있음
        givenRoom(SCHEDULED_START, isPublic);
        given(roomParticipantRepository.existsByRoomIdAndMemberId(ROOM_ID, MEMBER_ID)).willReturn(false);
        given(presenceStore.isConnectedOrReserved(ROOM_ID, MEMBER_ID)).willReturn(true);
        given(chatRepository.findPageAfter(ROOM_ID, 0L, PageRequest.of(0, SIZE + 1)))
                .willReturn(List.of(row(113L, MEMBER_ID)));

        // when
        ChatListResponse response = chatQueryService.getChats(ROOM_ID, MEMBER_ID, null, SIZE);

        // then
        assertThat(response.messages()).extracting(ChatMessageResponse::chatId)
                .containsExactly(113L);
    }

    @Test
    @DisplayName("진행 중인 방에서 시청 기록이 아직 저장되지 않았어도 입장해 있으면 조회한다")
    void getChats_liveRoomEnteredMemberBeforeRecord() {
        // given: 시작 시각은 지났지만 스케줄러가 시청 기록을 넣기 전
        givenRoom(LIVE_START, true);
        given(roomParticipantRepository.existsByRoomIdAndMemberId(ROOM_ID, MEMBER_ID)).willReturn(false);
        given(presenceStore.isConnectedOrReserved(ROOM_ID, MEMBER_ID)).willReturn(true);
        given(chatRepository.findPageAfter(ROOM_ID, 0L, PageRequest.of(0, SIZE + 1)))
                .willReturn(List.of(row(113L, MEMBER_ID)));

        // when
        ChatListResponse response = chatQueryService.getChats(ROOM_ID, MEMBER_ID, null, SIZE);

        // then
        assertThat(response.messages()).extracting(ChatMessageResponse::chatId)
                .containsExactly(113L);
    }

    @Test
    @DisplayName("종료된 공개방은 참여 기록 없이도 조회한다")
    void getChats_endedPublicRoom() {
        // given
        givenRoom(ENDED_START, true);
        given(chatRepository.findPageAfter(ROOM_ID, 0L, PageRequest.of(0, SIZE + 1)))
                .willReturn(List.of(row(113L, MEMBER_ID)));

        // when
        ChatListResponse response = chatQueryService.getChats(ROOM_ID, MEMBER_ID, null, SIZE);

        // then
        assertThat(response.messages()).extracting(ChatMessageResponse::chatId)
                .containsExactly(113L);
        verify(roomParticipantRepository, never()).existsByRoomIdAndMemberId(any(), any());
    }

    @Test
    @DisplayName("종료된 비공개방은 참여했던 회원이면 조회한다")
    void getChats_endedPrivateRoomParticipant() {
        // given
        givenRoom(ENDED_START, false);
        given(roomParticipantRepository.existsByRoomIdAndMemberId(ROOM_ID, MEMBER_ID)).willReturn(true);
        given(chatRepository.findPageAfter(ROOM_ID, 0L, PageRequest.of(0, SIZE + 1)))
                .willReturn(List.of(row(113L, MEMBER_ID)));

        // when
        ChatListResponse response = chatQueryService.getChats(ROOM_ID, MEMBER_ID, null, SIZE);

        // then
        assertThat(response.messages()).extracting(ChatMessageResponse::chatId)
                .containsExactly(113L);
    }

    @Test
    @DisplayName("종료된 비공개방에 참여하지 않았던 회원은 NOT_WATCHING_ROOM_PARTICIPANT 예외가 발생한다")
    void getChats_endedPrivateRoomNotParticipant() {
        // given
        givenRoom(ENDED_START, false);
        given(roomParticipantRepository.existsByRoomIdAndMemberId(ROOM_ID, MEMBER_ID)).willReturn(false);

        // when & then
        assertThatThrownBy(() -> chatQueryService.getChats(ROOM_ID, MEMBER_ID, null, SIZE))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", WatchingRoomErrorCode.NOT_WATCHING_ROOM_PARTICIPANT);
        verify(chatRepository, never()).findPageAfter(any(), anyLong(), any());
    }

    @Test
    @DisplayName("존재하지 않는 방이면 WATCHING_ROOM_NOT_FOUND 예외가 발생한다")
    void getChats_roomNotFound() {
        // given
        given(watchingRoomRepository.findById(ROOM_ID)).willReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> chatQueryService.getChats(ROOM_ID, MEMBER_ID, null, SIZE))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", WatchingRoomErrorCode.WATCHING_ROOM_NOT_FOUND);
        verify(chatRepository, never()).findPageAfter(any(), anyLong(), any());
    }

    private void givenRoom(LocalDateTime startAt, boolean isPublic) {
        given(watchingRoomRepository.findById(ROOM_ID))
                .willReturn(Optional.of(createRoom(startAt, isPublic)));
    }

    private WatchingRoom createRoom(LocalDateTime startAt, boolean isPublic) {
        Member host = Member.createLocalMember("host123", "{bcrypt}encoded-password", "host@example.com");
        ReflectionTestUtils.setField(host, "id", HOST_ID);

        WatchingRoom room = WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(240)
                .maxParticipants(100)
                .isPublic(isPublic)
                .privateCode(isPublic ? null : "102030")
                .startAt(startAt)
                .build();
        ReflectionTestUtils.setField(room, "id", ROOM_ID);
        return room;
    }

    private ChatRow row(Long chatId, Long senderId) {
        return new ChatRow(chatId, senderId, "닉네임" + senderId, null, "채팅 " + chatId, 0, LIVE_START);
    }
}
