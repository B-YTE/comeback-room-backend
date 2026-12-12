package com.comebackroom.domain.chat.handler;

import com.comebackroom.KafkaTestcontainersConfiguration;
import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.chat.dto.message.ChatActivityPayload;
import com.comebackroom.domain.chat.dto.response.ChatMessageResponse;
import com.comebackroom.domain.chat.entity.Chat;
import com.comebackroom.domain.chat.repository.ChatRepository;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityType;
import com.comebackroom.global.websocket.message.RoomMessageSender;
import com.comebackroom.global.websocket.message.RoomMessageType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Clock;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@Import({TestcontainersConfiguration.class, KafkaTestcontainersConfiguration.class})
@SpringBootTest
@DisplayName("CHAT 처리기 저장·중복 처리·커밋 후 방송")
class ChatActivityHandlerIntegrationTest {

    @Autowired
    private ChatActivityHandler chatActivityHandler;

    @Autowired
    private ChatRepository chatRepository;

    @Autowired
    private WatchingRoomRepository watchingRoomRepository;

    @Autowired
    private ProfileRepository profileRepository;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private Clock clock;

    @MockitoBean
    private RoomMessageSender roomMessageSender;

    private Member host;
    private Long roomId;

    @BeforeEach
    void setUp() {
        host = memberRepository.save(
                Member.createLocalMember("host1234", "{bcrypt}encoded-password", "host@example.com"));
        profileRepository.save(Profile.builder().member(host).nickname("사자").build());
        roomId = watchingRoomRepository.save(createRoom(host, LocalDateTime.now(clock).minusMinutes(2))).getId();
    }

    // 자식 테이블부터 지운다: chats → watching_rooms → profiles → members
    @AfterEach
    void tearDown() {
        chatRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        profileRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("저장한 채팅은 커밋 후 chatId와 보낸 사람 정보를 담아 시청방에 방송된다")
    void broadcastSavedChatAfterCommit() {
        // when
        chatActivityHandler.handle(chatMessage("여기 너무 좋다ㅠㅠ", 138));

        // then
        ArgumentCaptor<Object> payloadCaptor = ArgumentCaptor.forClass(Object.class);
        verify(roomMessageSender).sendToRoom(eq(RoomMessageType.CHAT_MESSAGE), eq(roomId), payloadCaptor.capture());
        ChatMessageResponse response = (ChatMessageResponse) payloadCaptor.getValue();
        Chat saved = chatRepository.findAll().getFirst();

        assertAll(
                () -> assertThat(response.chatId()).isEqualTo(saved.getId()),
                () -> assertThat(response.sender())
                        .isEqualTo(new ChatMessageResponse.Sender(host.getId(), "사자", null, true)),
                () -> assertThat(response.content()).isEqualTo("여기 너무 좋다ㅠㅠ"),
                () -> assertThat(response.videoPositionSecond()).isEqualTo(138),
                () -> assertThat(response.createdAt()).isNotNull()
        );
    }

    @Test
    @DisplayName("같은 메시지가 두 번 처리돼도 채팅은 1개만 저장되고 방송도 1번만 된다")
    void saveOnceWhenSameMessageDeliveredTwice() {
        // given
        RoomActivityMessage message = chatMessage("여기 너무 좋다ㅠㅠ", 138);

        // when: Kafka 재전달을 흉내 낸다
        chatActivityHandler.handle(message);
        chatActivityHandler.handle(message);

        // then
        assertThat(chatRepository.count()).isEqualTo(1);
        verify(roomMessageSender, times(1)).sendToRoom(eq(RoomMessageType.CHAT_MESSAGE), eq(roomId), any());
    }

    @Test
    @DisplayName("삭제된 시청방의 채팅은 예외 없이 건너뛰고 저장하지도 방송하지도 않는다")
    void skipChatOfDeletedRoom() {
        // given: 채팅이 Kafka에 있는 동안 방이 삭제된 상황
        RoomActivityMessage message = chatMessage("곧 시작한다!", 0);
        watchingRoomRepository.deleteById(roomId);

        // when & then
        assertThatCode(() -> chatActivityHandler.handle(message)).doesNotThrowAnyException();

        assertThat(chatRepository.count()).isZero();
        verify(roomMessageSender, never()).sendToRoom(any(), any(), any());
    }

    private RoomActivityMessage chatMessage(String content, int videoPositionSeconds) {
        return RoomActivityMessage.of(roomId, RoomActivityType.CHAT,
                new ChatActivityPayload(host.getId(), content, videoPositionSeconds).toMap());
    }

    private WatchingRoom createRoom(Member host, LocalDateTime startAt) {
        return WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(3600)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(startAt)
                .build();
    }
}