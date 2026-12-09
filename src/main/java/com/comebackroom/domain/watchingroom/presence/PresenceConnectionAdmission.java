package com.comebackroom.domain.watchingroom.presence;

import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.websocket.exception.WebSocketErrorCode;
import com.comebackroom.global.websocket.interceptor.ConnectionAdmission;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PresenceConnectionAdmission implements ConnectionAdmission {

    private final RoomPresenceStore presenceStore;

    @Override
    public void admit(Long memberId, Long roomId, String tabId) {
        ConnectResult result = presenceStore.connect(roomId, memberId, tabId);

        if (result == ConnectResult.NO_SEAT) {
            throw new BusinessException(WebSocketErrorCode.INVALID_TICKET);
        }
    }

}
