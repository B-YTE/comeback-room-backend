package com.comebackroom.domain.watchingroom.presence;

import com.comebackroom.domain.watchingroom.event.RoomDeletedEvent;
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
public class RoomDeletedWebSocketListener {

    private final RoomMessageSender roomMessageSender;
    private final RoomConnectionCloser connectionCloser;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRoomDeleted(RoomDeletedEvent event) {
        Long roomId = event.roomId();

        try {
            roomMessageSender.sendToRoom(RoomMessageType.ROOM_DELETED, roomId, null);
        } catch (RuntimeException e) {
            log.error("방 삭제 알림 전송 실패: roomId={}", roomId, e);
        }

        connectionCloser.closeAfterGrace(roomId);
    }
}
