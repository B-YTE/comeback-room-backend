package com.comebackroom.domain.reaction.service;

import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.reaction.burst.ReactionBurstAggregator;
import com.comebackroom.domain.reaction.dto.message.ReactionActivityPayload;
import com.comebackroom.domain.reaction.enums.ReactionType;
import com.comebackroom.domain.reaction.exception.ReactionErrorCode;
import com.comebackroom.domain.reaction.ratelimit.ReactionRateLimitResult;
import com.comebackroom.domain.reaction.ratelimit.ReactionRateLimiter;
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
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
@DisplayName("리액션 송신 서비스")
class ReactionServiceTest {

    private static final Long ROOM_ID = 15L;
    private static final Long MEMBER_ID = 7L;
    private static final int VIDEO_DURATION_SECONDS = 3600;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 22, 32, 18);

    @Mock
    private WatchingRoomRepository watchingRoomRepository;
    @Mock
    private RoomActivityProducer roomActivityProducer;
    @Mock
    private ReactionRateLimiter reactionRateLimiter;
    @Mock
    private ReactionBurstAggregator reactionBurstAggregator;
    private ReactionService reactionService;

    @BeforeEach
    void setUp() {
        // now를 NOW로 고정한 Clock을 넣어서 재생 위치와 방 상태가 매번 같게 계산되게 한다
        Instant fixedInstant = NOW.atZone(TimeZoneConfig.APPLICATION_ZONE_ID).toInstant();
        Clock fixedClock = Clock.fixed(fixedInstant, TimeZoneConfig.APPLICATION_ZONE_ID);
        reactionService = new ReactionService(
                watchingRoomRepository, roomActivityProducer, reactionRateLimiter, reactionBurstAggregator, fixedClock);
        // 기본은 통과. 제한 테스트에서 덮어쓰므로 lenient로 둔다
        lenient().when(reactionRateLimiter.tryAcquire(ROOM_ID, MEMBER_ID))
                .thenReturn(ReactionRateLimitResult.ALLOWED);
    }

    @Test
    @DisplayName("진행 중인 방의 리액션은 재생 위치와 함께 REACTION으로 발행한다")
    void sendReactionInLiveRoom() {
        // given
        givenRoom(NOW.minusSeconds(138));

        // when
        reactionService.send(ROOM_ID, MEMBER_ID, "HEART");

        // then
        RoomActivityMessage message = publishedMessage();
        assertAll(
                () -> assertThat(message.roomId()).isEqualTo(ROOM_ID),
                () -> assertThat(message.type()).isEqualTo(RoomActivityType.REACTION),
                () -> assertThat(message.payload()).isEqualTo(Map.of(
                        "memberId", MEMBER_ID,
                        "reactionType", "HEART",
                        "videoPositionSeconds", 138))
        );
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(ReactionType.class)
    @DisplayName("다섯 가지 리액션 종류를 모두 받아 같은 종류로 발행한다")
    void sendEveryReactionType(ReactionType reactionType) {
        // given
        givenRoom(NOW.minusSeconds(138));

        // when
        reactionService.send(ROOM_ID, MEMBER_ID, reactionType.name());

        // then
        assertThat(publishedPayload().reactionType()).isEqualTo(reactionType);
    }

    @Test
    @DisplayName("시작 시각 정각에 보낸 리액션은 재생 위치 0으로 발행한다")
    void sendReactionAtStartTime() {
        // given: now == startAt → statusAt은 LIVE (!now.isBefore(startAt))
        givenRoom(NOW);

        // when
        reactionService.send(ROOM_ID, MEMBER_ID, "CLAP");

        // then
        assertThat(publishedPayload().videoPositionSeconds()).isZero();
    }

    @Test
    @DisplayName("발행한 리액션은 발행이 끝난 뒤 묶음 집계에 더한다")
    void countBurstAfterPublishing() {
        // given
        givenRoom(NOW.minusSeconds(138));

        // when
        reactionService.send(ROOM_ID, MEMBER_ID, "FIRE");

        // then: 발행 → 집계 순서로 불렸는지 확인한다
        InOrder inOrder = inOrder(roomActivityProducer, reactionBurstAggregator);
        inOrder.verify(roomActivityProducer).send(any(RoomActivityMessage.class));
        inOrder.verify(reactionBurstAggregator).add(ROOM_ID, ReactionType.FIRE);
    }

    @Test
    @DisplayName("발행 요청이 예외로 끝나면 묶음 집계에 더하지 않는다")
    void doNotCountWhenPublishFails() {
        // given
        givenRoom(NOW.minusSeconds(138));
        willThrow(new IllegalStateException("Kafka 발행 실패")).given(roomActivityProducer).send(any());

        // when & then
        assertThatThrownBy(() -> reactionService.send(ROOM_ID, MEMBER_ID, "HEART"))
                .isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(reactionBurstAggregator);
    }

    @ParameterizedTest(name = "[{index}] \"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {"ANGRY", "heart", " HEART"})
    @DisplayName("지원하지 않는 리액션 종류면 INVALID_REACTION_TYPE 예외가 발생하고 방을 조회하지 않는다")
    void failWhenReactionTypeInvalid(String rawReactionType) {
        // when & then
        assertThatThrownBy(() -> reactionService.send(ROOM_ID, MEMBER_ID, rawReactionType))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ReactionErrorCode.INVALID_REACTION_TYPE);

        verifyNoInteractions(watchingRoomRepository, roomActivityProducer, reactionBurstAggregator);
    }

    @Test
    @DisplayName("시청방이 없으면 WATCHING_ROOM_NOT_FOUND 예외가 발생하고 발행하지 않는다")
    void failWhenRoomNotFound() {
        // given
        given(watchingRoomRepository.findById(ROOM_ID)).willReturn(Optional.empty());

        // when & then
        assertThatThrownBy(() -> reactionService.send(ROOM_ID, MEMBER_ID, "HEART"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", WatchingRoomErrorCode.WATCHING_ROOM_NOT_FOUND);

        verifyNoInteractions(roomActivityProducer, reactionBurstAggregator);
    }

    @ParameterizedTest(name = "시작 {0}초 전")
    @ValueSource(ints = {1, 600})
    @DisplayName("시작 전인 방이면 WATCHING_ROOM_NOT_STARTED 예외가 발생하고 발행하지 않는다")
    void failWhenRoomNotStarted(int secondsUntilStart) {
        // given
        givenRoom(NOW.plusSeconds(secondsUntilStart));

        // when & then
        assertThatThrownBy(() -> reactionService.send(ROOM_ID, MEMBER_ID, "HEART"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", WatchingRoomErrorCode.WATCHING_ROOM_NOT_STARTED);

        verifyNoInteractions(roomActivityProducer, reactionBurstAggregator);
    }

    @ParameterizedTest(name = "종료 {0}초 뒤")
    @ValueSource(ints = {0, 1, 600})   // 0 = 종료 시각과 같은 순간
    @DisplayName("종료 시각이 됐거나 지난 방이면 WATCHING_ROOM_ALREADY_ENDED 예외가 발생하고 발행하지 않는다")
    void failWhenRoomEnded(int secondsAfterEnd) {
        // given: endedAt = startAt + 영상 길이 → startAt을 영상 길이만큼 당기면 endedAt == NOW
        givenRoom(NOW.minusSeconds(VIDEO_DURATION_SECONDS + secondsAfterEnd));

        // when & then
        assertThatThrownBy(() -> reactionService.send(ROOM_ID, MEMBER_ID, "HEART"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", WatchingRoomErrorCode.WATCHING_ROOM_ALREADY_ENDED);

        verifyNoInteractions(roomActivityProducer, reactionBurstAggregator);
    }

    @Test
    @DisplayName("송신 제한에 처음 걸리면 REACTION_RATE_LIMITED 예외가 발생하고 방을 조회하지 않는다")
    void failWhenRateLimitedFirstTime() {
        // given
        given(reactionRateLimiter.tryAcquire(ROOM_ID, MEMBER_ID))
                .willReturn(ReactionRateLimitResult.REJECTED_WITH_ERROR);

        // when & then
        assertThatThrownBy(() -> reactionService.send(ROOM_ID, MEMBER_ID, "HEART"))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ReactionErrorCode.REACTION_RATE_LIMITED);

        verifyNoInteractions(watchingRoomRepository, roomActivityProducer, reactionBurstAggregator);
    }

    @Test
    @DisplayName("오류를 이미 알린 1초 안에 다시 제한에 걸리면 예외 없이 조용히 버린다")
    void dropSilentlyWhenRateLimitedAgain() {
        // given
        given(reactionRateLimiter.tryAcquire(ROOM_ID, MEMBER_ID))
                .willReturn(ReactionRateLimitResult.REJECTED_SILENTLY);

        // when & then
        assertThatCode(() -> reactionService.send(ROOM_ID, MEMBER_ID, "HEART"))
                .doesNotThrowAnyException();

        verifyNoInteractions(watchingRoomRepository, roomActivityProducer, reactionBurstAggregator);
    }

    @Test
    @DisplayName("종류가 잘못된 요청도 송신 제한을 먼저 거친다")
    void checkRateLimitBeforeReactionType() {
        // given: 제한에 걸린 상태에서 잘못된 종류를 보낸다
        given(reactionRateLimiter.tryAcquire(ROOM_ID, MEMBER_ID))
                .willReturn(ReactionRateLimitResult.REJECTED_SILENTLY);

        // when & then: 종류 검사까지 갔다면 INVALID_REACTION_TYPE 예외가 났을 것이다
        assertThatCode(() -> reactionService.send(ROOM_ID, MEMBER_ID, "ANGRY"))
                .doesNotThrowAnyException();

        verify(reactionRateLimiter).tryAcquire(ROOM_ID, MEMBER_ID);
    }

    private void givenRoom(LocalDateTime startAt) {
        given(watchingRoomRepository.findById(ROOM_ID)).willReturn(Optional.of(createRoom(startAt)));
    }

    // producer.send에 넘어간 메시지를 꺼낸다. send가 불리지 않았으면 여기서 실패한다
    private RoomActivityMessage publishedMessage() {
        ArgumentCaptor<RoomActivityMessage> captor = ArgumentCaptor.forClass(RoomActivityMessage.class);
        verify(roomActivityProducer).send(captor.capture());
        return captor.getValue();
    }

    // Consumer가 읽는 방식(from) 그대로 다시 읽어서, 발행한 Map이 Consumer와의 약속에 맞는지도 함께 확인한다
    private ReactionActivityPayload publishedPayload() {
        return ReactionActivityPayload.from(publishedMessage().payload());
    }

    private WatchingRoom createRoom(LocalDateTime startAt) {
        Member host = Member.createLocalMember("host123", "{bcrypt}encoded-password", "host@example.com");
        ReflectionTestUtils.setField(host, "id", 1L);

        WatchingRoom room = WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoTitle("컴백 뮤직비디오")
                .videoDurationSeconds(VIDEO_DURATION_SECONDS)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(startAt)
                .build();
        ReflectionTestUtils.setField(room, "id", ROOM_ID);
        return room;
    }
}