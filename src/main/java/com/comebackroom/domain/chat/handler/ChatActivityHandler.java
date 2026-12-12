package com.comebackroom.domain.chat.handler;

import com.comebackroom.domain.chat.dto.message.ChatActivityPayload;
import com.comebackroom.domain.chat.dto.response.ChatMessageResponse;
import com.comebackroom.domain.chat.entity.Chat;
import com.comebackroom.domain.chat.repository.ChatRepository;
import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.member.repository.ProfileRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.kafka.RoomActivityHandler;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityType;
import com.comebackroom.global.websocket.event.RoomMessageEvent;
import com.comebackroom.global.websocket.message.RoomMessageType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatActivityHandler implements RoomActivityHandler {

    private final ChatRepository chatRepository;
    private final WatchingRoomRepository watchingRoomRepository;
    private final ProfileRepository profileRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    public RoomActivityType supportedType() {
        return RoomActivityType.CHAT;
    }

    // 중복 확인, 저장, 방송 이벤트를 하나로 묶는다
    @Override
    @Transactional
    public void handle(RoomActivityMessage message) {
        // 1. 이미 저장된 메시지면 건너뛴다
        if (chatRepository.existsByMessageId(message.messageId())) {
            log.info("이미 저장된 채팅이라 건너뜁니다. roomId={}, messageId={}",
                    message.roomId(), message.messageId());
            return;
        }

        // 2. payload 해석: 형식이 깨졌으면 IllegalArgumentException → 재시도 없이 DLT
        ChatActivityPayload payload = ChatActivityPayload.from(message.payload());

        // 3. 방이 삭제된 뒤 도착한 채팅이면 건너뛴다
        Optional<WatchingRoom> foundRoom = watchingRoomRepository.findById(message.roomId());
        if (foundRoom.isEmpty()) {
            log.info("삭제된 시청방의 채팅이라 저장하지 않습니다. roomId={}, messageId={}",
                    message.roomId(), message.messageId());
            return;
        }
        WatchingRoom room = foundRoom.get();

        // 4. 보낸 사람 프로필
        Profile senderProfile = findProfile(payload.memberId());

        // 5. 저장: message_id unique 제약 위반(동시 처리)은 잡지 않고 그대로 던진다
        Chat chat = chatRepository.save(Chat.builder()
                .messageId(message.messageId())
                .room(room)
                .member(senderProfile.getMember())
                .content(payload.content())
                .videoPositionSeconds(payload.videoPositionSeconds())
                .build());

        // 6. 방송 이벤트: 실제 전송은 커밋 뒤 RoomMessageEventListener가 한다
        ChatMessageResponse response = ChatMessageResponse.of(
                chat, payload.memberId(), senderProfile, room.isHost(payload.memberId()));
        eventPublisher.publishEvent(new RoomMessageEvent(RoomMessageType.CHAT_MESSAGE, room.getId(), response));
    }

    private Profile findProfile(Long memberId) {
        return profileRepository.findByMemberId(memberId)
                .orElseThrow(() -> new IllegalStateException(
                        "채팅을 보낸 회원의 프로필이 없습니다. memberId=" + memberId));
    }
}
