package com.comebackroom.domain.reaction.controller;

import com.comebackroom.domain.reaction.dto.request.SendReactionRequest;
import com.comebackroom.domain.reaction.service.ReactionService;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.security.principal.MemberPrincipal;
import com.comebackroom.global.websocket.exception.WebSocketErrorCode;
import com.comebackroom.global.websocket.interceptor.StompAuthChannelInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.stereotype.Controller;

import java.util.Map;

@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
@Controller
@RequiredArgsConstructor
public class ReactionMessageController {

    private final ReactionService reactionService;

    // SEND /pub/watching-rooms/{roomId}/reactions
    @MessageMapping("/watching-rooms/{roomId}/reactions")
    public void send(@DestinationVariable Long roomId,
                     @Payload SendReactionRequest request,
                     MemberPrincipal principal,
                     SimpMessageHeaderAccessor headerAccessor) {
        validateConnectedRoom(roomId, headerAccessor);
        reactionService.send(roomId, principal.memberId(), request.reactionType());
    }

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
