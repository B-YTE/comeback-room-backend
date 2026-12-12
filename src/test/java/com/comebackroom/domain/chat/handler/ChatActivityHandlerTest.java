package com.comebackroom.domain.chat.handler;

import com.comebackroom.domain.chat.dto.message.ChatActivityPayload;
import com.comebackroom.domain.chat.dto.response.ChatMessageResponse;
import com.comebackroom.domain.chat.entity.Chat;
import com.comebackroom.domain.chat.repository.ChatRepository;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityType;
import com.comebackroom.global.websocket.event.RoomMessageEvent;
import com.comebackroom.global.websocket.message.RoomMessageType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
@DisplayName("CHAT 처리기")
class ChatActivityHandlerTest {

    private static final Long ROOM_ID = 15L;
    private static final Long HOST_ID = 1L;
    private static final Long MEMBER_ID = 7L;
    private static final Long CHAT_ID = 50211L;

    @Mock
    private ChatRepository chatRepository;

    @Mock
    private WatchingRoomRepository watchingRoomRepository;

    @Mock
    private ProfileRepository profileRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private ChatActivityHandler chatActivityHandler;

    @Test
    @DisplayName("처음 받은 채팅은 저장하고 CHAT_MESSAGE 방송 이벤트를 발행한다")
    void saveChatAndPublishEvent() {
        // given
        RoomActivityMessage message = chatMessage(MEMBER_ID, "여기 너무 좋다ㅠㅠ", 138);
        given(chatRepository.existsByMessageId(message.messageId())).willReturn(false);
        given(watchingRoomRepository.findById(ROOM_ID)).willReturn(Optional.of(createRoom()));
        Profile profile = givenProfile(MEMBER_ID, "사자");
        givenSaveAssignsId();

        // when
        chatActivityHandler.handle(message);

        // then: 저장한 채팅
        ArgumentCaptor<Chat> chatCaptor = ArgumentCaptor.forClass(Chat.class);
        verify(chatRepository).save(chatCaptor.capture());
        Chat saved = chatCaptor.getValue();
        assertAll(
                () -> assertThat(saved.getMessageId()).isEqualTo(message.messageId()),
                () -> assertThat(saved.getRoom().getId()).isEqualTo(ROOM_ID),
                () -> assertThat(saved.getMember()).isSameAs(profile.getMember()),
                () -> assertThat(saved.getContent()).isEqualTo("여기 너무 좋다ㅠㅠ"),
                () -> assertThat(saved.getVideoPositionSeconds()).isEqualTo(138)
        );

        // then: 발행한 방송 이벤트
        RoomMessageEvent event = publishedEvent();
        ChatMessageResponse response = (ChatMessageResponse) event.payload();
        assertAll(
                () -> assertThat(event.type()).isEqualTo(RoomMessageType.CHAT_MESSAGE),
                () -> assertThat(event.roomId()).isEqualTo(ROOM_ID),
                () -> assertThat(response.chatId()).isEqualTo(CHAT_ID),
                () -> assertThat(response.sender())
                        .isEqualTo(new ChatMessageResponse.Sender(MEMBER_ID, "사자", null, false)),
                () -> assertThat(response.content()).isEqualTo("여기 너무 좋다ㅠㅠ"),
                () -> assertThat(response.videoPositionSecond()).isEqualTo(138)
        );
    }

    @Test
    @DisplayName("방장이 보낸 채팅은 sender.isHost가 true다")
    void markHostWhenHostSendsChat() {
        // given
        RoomActivityMessage message = chatMessage(HOST_ID, "다들 반가워요", 0);
        given(chatRepository.existsByMessageId(message.messageId())).willReturn(false);
        given(watchingRoomRepository.findById(ROOM_ID)).willReturn(Optional.of(createRoom()));
        givenProfile(HOST_ID, "방장");
        givenSaveAssignsId();

        // when
        chatActivityHandler.handle(message);

        // then
        ChatMessageResponse response = (ChatMessageResponse) publishedEvent().payload();
        assertThat(response.sender().isHost()).isTrue();
    }

    @Test
    @DisplayName("이미 저장된 messageId면 저장과 방송을 하지 않는다")
    void skipDuplicateMessage() {
        // given: Kafka가 같은 메시지를 다시 전달한 상황
        RoomActivityMessage message = chatMessage(MEMBER_ID, "여기 너무 좋다ㅠㅠ", 138);
        given(chatRepository.existsByMessageId(message.messageId())).willReturn(true);

        // when
        chatActivityHandler.handle(message);

        // then
        verify(chatRepository, never()).save(any());
        verifyNoInteractions(watchingRoomRepository, profileRepository, eventPublisher);
    }

    @Test
    @DisplayName("시청방이 삭제됐으면 예외 없이 건너뛰고 저장하지 않는다")
    void skipWhenRoomDeleted() {
        // given
        RoomActivityMessage message = chatMessage(MEMBER_ID, "곧 시작한다!", 0);
        given(chatRepository.existsByMessageId(message.messageId())).willReturn(false);
        given(watchingRoomRepository.findById(ROOM_ID)).willReturn(Optional.empty());

        // when & then
        assertThatCode(() -> chatActivityHandler.handle(message)).doesNotThrowAnyException();

        verify(chatRepository, never()).save(any());
        verifyNoInteractions(profileRepository, eventPublisher);
    }

    @Test
    @DisplayName("payload 형식이 잘못되면 IllegalArgumentException이 발생하고 방을 조회하지 않는다")
    void failWhenPayloadMalformed() {
        // given: memberId, videoPositionSeconds가 빠진 payload
        RoomActivityMessage message =
                RoomActivityMessage.of(ROOM_ID, RoomActivityType.CHAT, Map.of("content", "안녕하세요"));
        given(chatRepository.existsByMessageId(message.messageId())).willReturn(false);

        // when & then
        assertThatThrownBy(() -> chatActivityHandler.handle(message))
                .isInstanceOf(IllegalArgumentException.class);

        verify(chatRepository, never()).save(any());
        verifyNoInteractions(watchingRoomRepository, profileRepository, eventPublisher);
    }

    @Test
    @DisplayName("보낸 사람의 프로필이 없으면 IllegalStateException이 발생하고 저장하지 않는다")
    void failWhenSenderProfileMissing() {
        // given
        RoomActivityMessage message = chatMessage(MEMBER_ID, "여기 너무 좋다ㅠㅠ", 138);
        given(chatRepository.existsByMessageId(message.messageId())).willReturn(false);
        given(watchingRoomRepository.findById(ROOM_ID)).willReturn(Optional.of(createRoom()));
        given(profileRepository.findByMemberId(MEMBER_ID)).willReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> chatActivityHandler.handle(message))
                .isInstanceOf(IllegalStateException.class);

        verify(chatRepository, never()).save(any());
        verifyNoInteractions(eventPublisher);
    }

    private RoomActivityMessage chatMessage(Long memberId, String content, int videoPositionSeconds) {
        return RoomActivityMessage.of(ROOM_ID, RoomActivityType.CHAT,
                new ChatActivityPayload(memberId, content, videoPositionSeconds).toMap());
    }

    private Profile givenProfile(Long memberId, String nickname) {
        Member member = Member.createLocalMember(
                "member" + memberId, "{bcrypt}encoded-password", "member" + memberId + "@example.com");
        ReflectionTestUtils.setField(member, "id", memberId);
        Profile profile = Profile.builder().member(member).nickname(nickname).build();
        given(profileRepository.findByMemberId(memberId)).willReturn(Optional.of(profile));
        return profile;
    }

    // save는 IDENTITY 전략이라 실제로는 INSERT 뒤 id가 채워진다. 그 동작을 흉내 낸다
    private void givenSaveAssignsId() {
        given(chatRepository.save(any(Chat.class))).willAnswer(invocation -> {
            Chat chat = invocation.getArgument(0);
            ReflectionTestUtils.setField(chat, "id", CHAT_ID);
            return chat;
        });
    }

    private RoomMessageEvent publishedEvent() {
        ArgumentCaptor<RoomMessageEvent> eventCaptor = ArgumentCaptor.forClass(RoomMessageEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        return eventCaptor.getValue();
    }

    private WatchingRoom createRoom() {
        Member host = Member.createLocalMember("host123", "{bcrypt}encoded-password", "host@example.com");
        ReflectionTestUtils.setField(host, "id", HOST_ID);

        WatchingRoom room = WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(3600)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(LocalDateTime.of(2026, 12, 12, 22, 30))
                .build();
        ReflectionTestUtils.setField(room, "id", ROOM_ID);
        return room;
    }
}