package com.comebackroom.domain.reaction.handler;

import com.comebackroom.domain.reaction.dto.message.ReactionActivityPayload;
import com.comebackroom.domain.reaction.repository.ReactionRepository;
import com.comebackroom.global.kafka.RoomActivityHandler;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
@Slf4j
@Component
@RequiredArgsConstructor
public class ReactionActivityHandler implements RoomActivityHandler {

    private final ReactionRepository reactionRepository;
    private final Clock clock;

    @Override
    public RoomActivityType supportedType() {
        return RoomActivityType.REACTION;
    }

    @Override
    @Transactional
    public void handle(RoomActivityMessage message) {
        // 1. payload 해석: 형식이 깨졌으면 IllegalArgumentException → 재시도 없이 DLT
        ReactionActivityPayload payload = ReactionActivityPayload.from(message.payload());

        // 2. 저장: 같은 message_id가 이미 있으면 DB가 건너뛴다 (중복 전달 대비)
        int inserted = reactionRepository.insertIfAbsent(
                message.messageId(),
                message.roomId(),
                payload.memberId(),
                payload.reactionType().name(),
                payload.videoPositionSeconds(),
                LocalDateTime.now(clock));

        if (inserted == 0) {
            log.info("이미 저장된 리액션이라 건너뜁니다. roomId={}, messageId={}",
                    message.roomId(), message.messageId());
        }
    }
}
