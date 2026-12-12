package com.comebackroom.domain.chat.service;

import com.comebackroom.domain.chat.dto.message.ChatActivityPayload;
import com.comebackroom.domain.chat.exception.ChatErrorCode;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomStatus;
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

@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatService {

    private static final int MAX_CONTENT_LENGTH = 200;

    private final WatchingRoomRepository watchingRoomRepository;
    private final RoomActivityProducer roomActivityProducer;
    private final Clock clock;

    // Kafka 전송을 기다리는 동안 DB 커넥션을 잡고 있지 않기 위해 트랜잭션 걸지 않는다
    public void send(Long roomId, Long memberId, String rawContent) {
        String content = normalizeContent(rawContent);
        WatchingRoom room = getWatchingRoom(roomId);
        LocalDateTime now = LocalDateTime.now(clock);

        validateRoomNotEnded(room, now);
        int videoPositionSeconds = calculateVideoPosition(room, now);

        ChatActivityPayload payload = new ChatActivityPayload(memberId, content, videoPositionSeconds);
        roomActivityProducer.send(
                RoomActivityMessage.of(roomId, RoomActivityType.CHAT, payload.toMap()));
        log.debug("채팅 발행 roomId={}, memberId={}", roomId, memberId);
    }

    // 앞뒤 공백을 뺀 뒤 1~200자인지 확인하고, 공백을 뺀 값을 돌려준다
    private String normalizeContent(String rawContent) {
        if (rawContent == null) {
            throw new BusinessException(ChatErrorCode.INVALID_CHAT_CONTENT);
        }
        String content = rawContent.strip();
        int length = content.codePointCount(0, content.length());
        if (length == 0 || length > MAX_CONTENT_LENGTH) {
            throw new BusinessException(ChatErrorCode.INVALID_CHAT_CONTENT);
        }
        return content;
    }

    private WatchingRoom getWatchingRoom(Long roomId) {
        return watchingRoomRepository.findById(roomId)
                .orElseThrow(() -> new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_FOUND));
    }

    private void validateRoomNotEnded(WatchingRoom room, LocalDateTime now) {
        if (room.statusAt(now) == RoomStatus.ENDED) {
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_ALREADY_ENDED);
        }
    }

    private int calculateVideoPosition(WatchingRoom room, LocalDateTime now) {
        return room.isLiveAt(now) ? room.currentPositionSecondsAt(now) : 0;
    }
}
