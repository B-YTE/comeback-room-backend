package com.comebackroom.domain.watchingroom.presence;

import com.comebackroom.domain.watchingroom.event.RoomEndedEvent;
import com.comebackroom.domain.watchingroom.event.RoomStartedEvent;
import com.comebackroom.global.websocket.message.RoomMessageSender;
import com.comebackroom.global.websocket.message.RoomMessageType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class RoomLifecycleWebSocketListener {

    private final RoomMessageSender roomMessageSender;
    private final RoomConnectionCloser connectionCloser;


    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRoomStarted(RoomStartedEvent event) {
        Long roomId = event.roomId();

        try {
            roomMessageSender.sendToRoom(RoomMessageType.ROOM_STARTED, roomId, null);
        } catch (RuntimeException e) {
            log.error("방 시작 알림 전송 실패: roomId={}", roomId, e);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRoomEnded(RoomEndedEvent endedEvent) {
        Long roomId = endedEvent.roomId();

        try {
            roomMessageSender.sendToRoom(RoomMessageType.ROOM_ENDED, roomId, null);
        } catch (RuntimeException e) {
            log.error("방 종료 알림 전송 실패: roomId={}", roomId, e);
        }

        connectionCloser.closeAfterGrace(roomId);
    }
}
