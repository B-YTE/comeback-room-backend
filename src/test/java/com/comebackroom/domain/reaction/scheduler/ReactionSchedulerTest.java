package com.comebackroom.domain.reaction.scheduler;

import com.comebackroom.domain.reaction.burst.ReactionBurstAggregator;
import com.comebackroom.domain.reaction.dto.response.ReactionBurstPayload;
import com.comebackroom.domain.reaction.ratelimit.ReactionRateLimiter;
import com.comebackroom.global.websocket.message.RoomMessageSender;
import com.comebackroom.global.websocket.message.RoomMessageType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static com.comebackroom.domain.reaction.enums.ReactionType.*;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("리액션 스케줄러")
public class ReactionSchedulerTest {

    private static final Long ROOM_ID = 15L;
    private static final Long OTHER_ROOM_ID = 16L;

    @Mock
    private ReactionRateLimiter reactionRateLimiter;
    @Mock
    private RoomMessageSender roomMessageSender;
    private ReactionBurstAggregator aggregator;
    private ReactionScheduler reactionScheduler;

    @BeforeEach
    void setUp() {
        aggregator = new ReactionBurstAggregator();
        reactionScheduler = new ReactionScheduler(reactionRateLimiter, aggregator, roomMessageSender);
    }

    @Test
    @DisplayName("방마다 모은 개수를 REACTION_BURST로 보낸다")
    void sendBurstPerRoom() {
        // given
        aggregator.add(ROOM_ID, HEART);
        aggregator.add(ROOM_ID, HEART);
        aggregator.add(ROOM_ID, FIRE);
        aggregator.add(OTHER_ROOM_ID, CLAP);

        // when
        reactionScheduler.sendReactionBursts();

        // then
        verify(roomMessageSender).sendToRoom(RoomMessageType.REACTION_BURST, ROOM_ID,
                ReactionBurstPayload.from(Map.of(HEART, 2, FIRE, 1)));
        verify(roomMessageSender).sendToRoom(RoomMessageType.REACTION_BURST, OTHER_ROOM_ID,
                ReactionBurstPayload.from(Map.of(CLAP, 1)));
        verifyNoMoreInteractions(roomMessageSender);
    }

    @Test
    @DisplayName("들어온 리액션이 없으면 아무것도 보내지 않는다")
    void sendNothingWhenNoReaction() {
        // when
        reactionScheduler.sendReactionBursts();

        // then
        verifyNoMoreInteractions(roomMessageSender);
    }

    @Test
    @DisplayName("한 방의 전송이 실패해도 다른 방에는 보낸다")
    void keepSendingWhenOneRoomFails() {
        // given: 15번 방으로 보낼 때만 실패한다
        aggregator.add(ROOM_ID, HEART);
        aggregator.add(OTHER_ROOM_ID, CLAP);
        willAnswer(invocation -> {
            if (ROOM_ID.equals(invocation.getArgument(1))) {
                throw new IllegalStateException("전송 실패");
            }
            return null;
        }).given(roomMessageSender).sendToRoom(any(), any(), any());

        // when & then: 예외가 스케줄러 밖으로 나가지 않는다
        assertThatCode(() -> reactionScheduler.sendReactionBursts()).doesNotThrowAnyException();

        verify(roomMessageSender).sendToRoom(RoomMessageType.REACTION_BURST, OTHER_ROOM_ID,
                ReactionBurstPayload.from(Map.of(CLAP, 1)));
    }

    @Test
    @DisplayName("전송에 실패한 묶음은 다음 실행에서 다시 보내지 않는다")
    void doNotResendFailedBurst() {
        // given
        aggregator.add(ROOM_ID, HEART);
        willThrow(new IllegalStateException("전송 실패"))
                .given(roomMessageSender).sendToRoom(any(), any(), any());

        // when: 두 번 실행
        reactionScheduler.sendReactionBursts();
        reactionScheduler.sendReactionBursts();

        // then: 첫 실행에서 한 번만 시도한다 (명세: 재전송 없음)
        verify(roomMessageSender, times(1)).sendToRoom(any(), any(), any());
    }

    @Test
    @DisplayName("정리 작업은 송신 제한기의 쉬는 통 정리를 부른다")
    void evictIdleRateLimitBuckets() {
        // when
        reactionScheduler.evictIdleRateLimitBuckets();

        // then
        verify(reactionRateLimiter).evictIdleBuckets();
    }
}
