package com.comebackroom.domain.chat.controller;

import com.comebackroom.domain.chat.dto.request.SendChatRequest;
import com.comebackroom.domain.chat.exception.ChatErrorCode;
import com.comebackroom.domain.chat.service.ChatService;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.exception.ErrorCode;
import com.comebackroom.global.exception.GlobalErrorCode;
import com.comebackroom.global.security.principal.MemberPrincipal;
import com.comebackroom.global.websocket.exception.WebSocketErrorCode;
import com.comebackroom.global.websocket.interceptor.StompAuthChannelInterceptor;
import com.comebackroom.global.websocket.message.RoomMessageSender;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.messaging.converter.MessageConversionException;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.stereotype.Controller;

import java.util.Map;

@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
@Controller
@RequiredArgsConstructor
public class ChatMessageController {

    private final ChatService chatService;
    private final RoomMessageSender roomMessageSender;

    // SEND /pub/watching-rooms/{roomId}/chats
    @MessageMapping("/watching-rooms/{roomId}/chats")
    public void send(@DestinationVariable Long roomId,
                     @Payload SendChatRequest request,
                     MemberPrincipal principal,
                     SimpMessageHeaderAccessor headerAccessor) {
        validateConnectedRoom(roomId, headerAccessor);
        chatService.send(roomId, principal.memberId(), request.content());
    }

    // 인터셉터는 SUBSCRIBE의 방 번호만 비교하므로 SEND의 방 번호는 여기서 비교한다
    private void validateConnectedRoom(Long roomId, SimpMessageHeaderAccessor headerAccessor) {
        Map<String, Object> attributes = headerAccessor.getSessionAttributes();
        Object connectedRoomId = attributes == null
                ? null
                : attributes.get(StompAuthChannelInterceptor.ROOM_ID_ATTRIBUTE);

        if (!roomId.equals(connectedRoomId)) {
            throw new BusinessException(WebSocketErrorCode.NOT_ROOM_PARTICIPANT);
        }
    }
}
