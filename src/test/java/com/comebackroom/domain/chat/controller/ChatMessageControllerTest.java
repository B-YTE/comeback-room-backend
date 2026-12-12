package com.comebackroom.domain.chat.controller;

import com.comebackroom.domain.chat.dto.request.SendChatRequest;
import com.comebackroom.domain.chat.service.ChatService;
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
@DisplayName("채팅 송신 STOMP 컨트롤러")
class ChatMessageControllerTest {

    private static final Long ROOM_ID = 15L;
    private static final Long OTHER_ROOM_ID = 16L;
    private static final Long MEMBER_ID = 7L;

    @Mock
    private ChatService chatService;

    @InjectMocks
    private ChatMessageController chatMessageController;

    @Test
    @DisplayName("연결한 방과 경로의 방이 같으면 채팅 서비스에 방, 회원, 내용을 넘긴다")
    void sendWhenRoomMatches() {
        // given: ticket으로 15번 방에 연결한 세션
        SimpMessageHeaderAccessor headerAccessor = connectedTo(ROOM_ID);

        // when
        chatMessageController.send(ROOM_ID, new SendChatRequest("여기 너무 좋다ㅠㅠ"),
                new MemberPrincipal(MEMBER_ID), headerAccessor);

        // then
        verify(chatService).send(ROOM_ID, MEMBER_ID, "여기 너무 좋다ㅠㅠ");
    }

    @Test
    @DisplayName("연결한 방과 경로의 방이 다르면 NOT_ROOM_PARTICIPANT 예외가 발생하고 서비스를 호출하지 않는다")
    void failWhenRoomDiffers() {
        // given: 15번 방에 연결한 세션이 16번 방 주소로 보낸다
        SimpMessageHeaderAccessor headerAccessor = connectedTo(ROOM_ID);
        SendChatRequest request = new SendChatRequest("안녕");
        MemberPrincipal principal = new MemberPrincipal(MEMBER_ID);

        // when & then
        assertThatThrownBy(() -> chatMessageController.send(OTHER_ROOM_ID, request, principal, headerAccessor))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", WebSocketErrorCode.NOT_ROOM_PARTICIPANT);

        verifyNoInteractions(chatService);
    }

    @Test
    @DisplayName("세션에 연결한 방 정보가 없으면 NOT_ROOM_PARTICIPANT 예외가 발생한다")
    void failWhenConnectedRoomMissing() {
        // given: 세션 속성이 아예 없는 메시지
        SimpMessageHeaderAccessor headerAccessor = SimpMessageHeaderAccessor.create();
        SendChatRequest request = new SendChatRequest("안녕");
        MemberPrincipal principal = new MemberPrincipal(MEMBER_ID);

        // when & then
        assertThatThrownBy(() -> chatMessageController.send(ROOM_ID, request, principal, headerAccessor))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", WebSocketErrorCode.NOT_ROOM_PARTICIPANT);

        verifyNoInteractions(chatService);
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