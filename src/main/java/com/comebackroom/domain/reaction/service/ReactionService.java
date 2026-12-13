package com.comebackroom.domain.reaction.service;

import com.comebackroom.domain.reaction.burst.ReactionBurstAggregator;
import com.comebackroom.domain.reaction.dto.message.ReactionActivityPayload;
import com.comebackroom.domain.reaction.enums.ReactionType;
import com.comebackroom.domain.reaction.exception.ReactionErrorCode;
import com.comebackroom.domain.reaction.ratelimit.ReactionRateLimiter;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.exception.WatchingRoomErrorCode;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityProducer;
import com.comebackroom.global.kafka.RoomActivityType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Arrays;

@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
@Slf4j
@Service
@RequiredArgsConstructor
public class ReactionService {

    private final WatchingRoomRepository watchingRoomRepository;
    private final RoomActivityProducer roomActivityProducer;
    private final ReactionRateLimiter reactionRateLimiter;
    private final ReactionBurstAggregator reactionBurstAggregator;
    private final Clock clock;

    // Kafka 전송 동안 DB 커넥션을 잡지 않도록 트랜잭션 걸지 않음
    public void send(Long roomId, Long memberId, String rawReactionType) {
        if (!acquire(roomId, memberId)) {
            return;
        }
        ReactionType reactionType = parseReactionType(rawReactionType);
        WatchingRoom room = getWatchingRoom(roomId);
        LocalDateTime now = LocalDateTime.now(clock);

        validateRoomLive(room, now);
        int videoPositionSeconds = room.currentPositionSecondsAt(now);

        ReactionActivityPayload payload = new ReactionActivityPayload(memberId, reactionType, videoPositionSeconds);
        roomActivityProducer.send(
                RoomActivityMessage.of(roomId, RoomActivityType.REACTION, payload.toMap()));
        reactionBurstAggregator.add(roomId, reactionType);
        log.debug("리액션 발행 roomId={}, memberId={}, type={}", roomId, memberId, reactionType);
    }

    // 잘못된 요청도 제한에 걸리도록 종류 검사보다 먼저 센다
    private boolean acquire(Long roomId, Long memberId) {
        return switch (reactionRateLimiter.tryAcquire(roomId, memberId)) {
            case ALLOWED -> true;
            case REJECTED_WITH_ERROR -> throw new BusinessException(ReactionErrorCode.REACTION_RATE_LIMITED);
            case REJECTED_SILENTLY -> false;
        };
    }

    // 이름이 정확히 같은 상수를 찾는다
    private ReactionType parseReactionType(String rawReactionType) {
        return Arrays.stream(ReactionType.values())
                .filter(type -> type.name().equals(rawReactionType))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ReactionErrorCode.INVALID_REACTION_TYPE));
    }

    private WatchingRoom getWatchingRoom(Long roomId) {
        return watchingRoomRepository.findById(roomId)
                .orElseThrow(() -> new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_FOUND));
    }

    private void validateRoomLive(WatchingRoom room, LocalDateTime now) {
        switch (room.statusAt(now)) {
            case SCHEDULED -> throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_STARTED);
            case ENDED -> throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_ALREADY_ENDED);
            case LIVE -> { }
        }
    }
}
