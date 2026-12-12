package com.comebackroom.domain.chat.service;

import com.comebackroom.domain.chat.dto.message.ChatActivityPayload;
import com.comebackroom.domain.chat.exception.ChatErrorCode;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.exception.WatchingRoomErrorCode;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.config.TimeZoneConfig;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityProducer;
import com.comebackroom.global.kafka.RoomActivityType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
@DisplayName("채팅 송신 서비스")
public class ChatServiceTest {

    private static final Long ROOM_ID = 15L;
    private static final Long MEMBER_ID = 7L;
    private static final int VIDEO_DURATION_SECONDS = 3600;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 22, 32, 18);

    @Mock
    private WatchingRoomRepository watchingRoomRepository;
    @Mock
    private RoomActivityProducer roomActivityProducer;
    private ChatService chatService;

    @BeforeEach
    void setUp() {
        Instant fixedInstant = NOW.atZone(TimeZoneConfig.APPLICATION_ZONE_ID).toInstant();
        Clock fixedClock = Clock.fixed(fixedInstant, TimeZoneConfig.APPLICATION_ZONE_ID);
        chatService = new ChatService(watchingRoomRepository, roomActivityProducer, fixedClock);
    }

    @Test
    @DisplayName("진행 중인 방의 채팅은 앞뒤 공백을 빼고 재생 위치와 함께 CHAT으로 발행한다")
    void sendChatInLiveRoom() {
        // given
        WatchingRoom room = createRoom(NOW.minusSeconds(138));
        given(watchingRoomRepository.findById(ROOM_ID)).willReturn(Optional.of(room));

        // when
        chatService.send(ROOM_ID, MEMBER_ID, "  여기 너무 좋다ㅠㅠ  ");

        // then
        ArgumentCaptor<RoomActivityMessage> captor = ArgumentCaptor.forClass(RoomActivityMessage.class);
        verify(roomActivityProducer).send(captor.capture());
        RoomActivityMessage message = captor.getValue();

        assertAll(
                () -> assertThat(message.roomId()).isEqualTo(ROOM_ID),
                () -> assertThat(message.type()).isEqualTo(RoomActivityType.CHAT),
                () -> assertThat(message.payload()).isEqualTo(Map.of(
                        "memberId", MEMBER_ID,
                        "content", "여기 너무 좋다ㅠㅠ",
                        "videoPositionSeconds", 138))
        );
    }

    @Test
    @DisplayName("대기 중인 방의 채팅은 재생 위치 0으로 발행한다")
    void sendChatInScheduledRoomAtPositionZero() {
        // given
        givenRoom(NOW.plusMinutes(10));

        // when
        chatService.send(ROOM_ID, MEMBER_ID, "곧 시작한다!");

        // then
        assertThat(publishedPayload().videoPositionSeconds()).isZero();
    }

    @DisplayName("진행 중인 방의 재생 위치는 시작 시각부터 지난 초다")
    void calculateVideoPositionInLiveRoom(long secondsSinceStart, int expectedPosition) {
        // given
        givenRoom(NOW.minusSeconds(secondsSinceStart));

        // when
        chatService.send(ROOM_ID, MEMBER_ID, "와");

        // then
        assertThat(publishedPayload().videoPositionSeconds()).isEqualTo(expectedPosition);
    }

    @Test
    @DisplayName("앞뒤 공백을 뺀 길이가 200자 이내면 보낼 수 있다")
    void sendMaxLengthContentAfterStrip() {
        // given
        givenRoom(NOW.minusSeconds(138));
        String content = "가".repeat(200);

        // when
        chatService.send(ROOM_ID, MEMBER_ID, " " + content + " ");

        // then
        assertThat(publishedPayload().content()).isEqualTo(content);
    }

    @Test
    @DisplayName("이모지는 한 글자로 세서 200개까지 보낼 수 있다")
    void countEmojiAsOneCharacter() {
        // given
        givenRoom(NOW.minusSeconds(138));
        String emojis = "😭".repeat(200);

        // when
        chatService.send(ROOM_ID, MEMBER_ID, emojis);

        // then
        assertThat(publishedPayload().content()).isEqualTo(emojis);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n", "\u3000\u3000"})
    @DisplayName("내용이 없거나 공백뿐이면 INVALID_CHAT_CONTENT 예외가 발생하고 방을 조회하지 않는다")
    void failWhenContentBlank(String content) {
        assertThatThrownBy(() -> chatService.send(ROOM_ID, MEMBER_ID, content))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ChatErrorCode.INVALID_CHAT_CONTENT);

        verifyNoInteractions(watchingRoomRepository, roomActivityProducer);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("tooLongContents")
    @DisplayName("앞뒤 공백을 뺀 내용이 200자를 넘으면 INVALID_CHAT_CONTENT 예외가 발생한다")
    void failWhenContentTooLong(String description, String content) {
        assertThatThrownBy(() -> chatService.send(ROOM_ID, MEMBER_ID, content))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ChatErrorCode.INVALID_CHAT_CONTENT);

        verifyNoInteractions(watchingRoomRepository, roomActivityProducer);
    }

    @Test
    @DisplayName("시청방이 없으면 WATCHING_ROOM_NOT_FOUND 예외가 발생한다")
    void failWhenRoomNotFound() {
        // given
        given(watchingRoomRepository.findById(ROOM_ID)).willReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> chatService.send(ROOM_ID, MEMBER_ID, "안녕하세요"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", WatchingRoomErrorCode.WATCHING_ROOM_NOT_FOUND);

        verifyNoInteractions(roomActivityProducer);
    }

    @ParameterizedTest(name = "종료 {0}초 뒤")
    @ValueSource(ints = {0, 1, 600})   // 0 = 종료 시각과 같은 순간
    @DisplayName("종료 시각이 됐거나 지난 방이면 WATCHING_ROOM_ALREADY_ENDED 예외가 발생하고 발행하지 않는다")
    void failWhenRoomEnded(int secondsAfterEnd) {
        // given
        givenRoom(NOW.minusSeconds(VIDEO_DURATION_SECONDS + secondsAfterEnd));

        // when & then
        assertThatThrownBy(() -> chatService.send(ROOM_ID, MEMBER_ID, "안녕하세요"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", WatchingRoomErrorCode.WATCHING_ROOM_ALREADY_ENDED);

        verifyNoInteractions(roomActivityProducer);
    }

    static Stream<Arguments> tooLongContents() {
        return Stream.of(
                Arguments.of("한글 201자", "가".repeat(201)),
                Arguments.of("이모지 201개", "😭".repeat(201)),
                Arguments.of("앞뒤 공백을 빼도 201자", "  " + "가".repeat(201) + "  ")
        );
    }

    private void givenRoom(LocalDateTime startAt) {
        given(watchingRoomRepository.findById(ROOM_ID)).willReturn(Optional.of(createRoom(startAt)));
    }

    private RoomActivityMessage publishedMessage() {
        ArgumentCaptor<RoomActivityMessage> captor = ArgumentCaptor.forClass(RoomActivityMessage.class);
        verify(roomActivityProducer).send(captor.capture());
        return captor.getValue();
    }

    private ChatActivityPayload publishedPayload() {
        return ChatActivityPayload.from(publishedMessage().payload());
    }

    private WatchingRoom createRoom(LocalDateTime startAt) {
        Member host = Member.createLocalMember("host123", "{bcrypt}encoded-password", "host@example.com");
        ReflectionTestUtils.setField(host, "id", 1L);

        WatchingRoom room = WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoTitle("https://www.youtube.com/watch?v=example")
                .videoDurationSeconds(VIDEO_DURATION_SECONDS)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(startAt)
                .build();
        ReflectionTestUtils.setField(room, "id", ROOM_ID);
        return room;
    }
}
