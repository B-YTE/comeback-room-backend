package com.comebackroom.domain.reaction.controller;

import com.comebackroom.domain.reaction.dto.request.SendReactionRequest;
import com.comebackroom.domain.reaction.service.ReactionService;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.security.principal.MemberPrincipal;
import com.comebackroom.global.websocket.exception.WebSocketErrorCode;
import com.comebackroom.global.websocket.interceptor.StompAuthChannelInterceptor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
@DisplayName("리액션 송신 STOMP 컨트롤러")
class ReactionMessageControllerTest {

    private static final Long ROOM_ID = 15L;
    private static final Long OTHER_ROOM_ID = 16L;
    private static final long MEMBER_ID = 7L;

    @Mock
    private ReactionService reactionService;

    @InjectMocks
    private ReactionMessageController reactionMessageController;

    @Test
    @DisplayName("연결한 방과 경로의 방이 같으면 리액션 서비스에 방, 회원, 리액션 종류를 넘긴다")
    void sendWhenRoomMatches() {
        // given
        SimpMessageHeaderAccessor headerAccessor = connectedTo(ROOM_ID);

        // when
        reactionMessageController.send(ROOM_ID, new SendReactionRequest("HEART"),
                new MemberPrincipal(MEMBER_ID), headerAccessor);

        // then
        verify(reactionService).send(ROOM_ID, MEMBER_ID, "HEART");
    }

    @Test
    @DisplayName("연결한 방과 경로의 방이 다르면 NOT_ROOM_PARTICIPANT 예외가 발생하고 서비스를 호출하지 않는다")
    void failWhenRoomDiffers() {
        // given
        SimpMessageHeaderAccessor headerAccessor = connectedTo(ROOM_ID);
        SendReactionRequest request = new SendReactionRequest("HEART");
        MemberPrincipal principal = new MemberPrincipal(MEMBER_ID);

        // when & then
        assertThatThrownBy(() -> reactionMessageController.send(OTHER_ROOM_ID, request, principal, headerAccessor))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", WebSocketErrorCode.NOT_ROOM_PARTICIPANT);

        verifyNoInteractions(reactionService);
    }

    @Test
    @DisplayName("세션에 연결한 방 정보가 없으면 NOT_ROOM_PARTICIPANT 예외가 발생하고 서비스를 호출하지 않는다")
    void failWhenConnectedRoomMissing() {
        // given: 세션 속성이 아예 없는 메시지
        SimpMessageHeaderAccessor headerAccessor = SimpMessageHeaderAccessor.create();
        SendReactionRequest request = new SendReactionRequest("HEART");
        MemberPrincipal principal = new MemberPrincipal(MEMBER_ID);

        // when & then
        assertThatThrownBy(() -> reactionMessageController.send(ROOM_ID, request, principal, headerAccessor))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", WebSocketErrorCode.NOT_ROOM_PARTICIPANT);

        verifyNoInteractions(reactionService);
    }

    // CONNECT 때 인터셉터가 세션 속성에 roomId를 넣은 상태를 흉내 낸다
    private SimpMessageHeaderAccessor connectedTo(Long connectedRoomId) {
        SimpMessageHeaderAccessor headerAccessor = SimpMessageHeaderAccessor.create();
        Map<String, Object> sessionAttributes = new HashMap<>();
        sessionAttributes.put(StompAuthChannelInterceptor.ROOM_ID_ATTRIBUTE, connectedRoomId);
        headerAccessor.setSessionAttributes(sessionAttributes);
        return headerAccessor;
    }
}
