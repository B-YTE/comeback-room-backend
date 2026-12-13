package com.comebackroom.domain.reaction.scheduler;

import com.comebackroom.domain.reaction.burst.ReactionBurstAggregator;
import com.comebackroom.domain.reaction.dto.response.ReactionBurstPayload;
import com.comebackroom.domain.reaction.entity.Reaction;
import com.comebackroom.domain.reaction.ratelimit.ReactionRateLimiter;
import com.comebackroom.global.websocket.message.RoomMessageSender;
import com.comebackroom.global.websocket.message.RoomMessageType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class ReactionScheduler {

    static final long BURST_INTERVAL_MILLS = 200;

    private final ReactionRateLimiter reactionRateLimiter;
    private final ReactionBurstAggregator reactionBurstAggregator;
    private final RoomMessageSender roomMessageSender;

    // 시작 시각 기준으로 200ms마다 실행해서 간격을 일정하게 유지한다
    @Scheduled(fixedRate = BURST_INTERVAL_MILLS)
    public void sendReactionBursts() {
        reactionBurstAggregator.drain().forEach((roomId, counts) -> {
            try {
                roomMessageSender.sendToRoom(
                        RoomMessageType.REACTION_BURST, roomId, ReactionBurstPayload.from(counts));
            } catch (RuntimeException e) {
                // 한 번의 실패가 다른 방의 전송을 막지 않게 한다
                log.error("리액션 묶음 전송 실패 roomId={}", roomId, e);
            }
        });
    }

    // 나간 회원의 통이 메모리에 쌓이지 않도록 정리한다
    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
    public void evictIdleRateLimitBuckets() {
        reactionRateLimiter.evictIdleBuckets();
    }
}
