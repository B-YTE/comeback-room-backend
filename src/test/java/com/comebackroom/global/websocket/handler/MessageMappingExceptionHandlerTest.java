package com.comebackroom.global.websocket.handler;

import com.comebackroom.domain.chat.exception.ChatErrorCode;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.exception.GlobalErrorCode;
import com.comebackroom.global.security.principal.MemberPrincipal;
import com.comebackroom.global.websocket.message.RoomMessageSender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.converter.MessageConversionException;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;

import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
@DisplayName("STOMP 메시지 처리 예외 핸들러")
class MessageMappingExceptionHandlerTest {

    private static final Long MEMBER_ID = 7L;
    private static final String DESTINATION = "/pub/watching-rooms/15/chats";

    @Mock
    private RoomMessageSender roomMessageSender;

    @InjectMocks
    private MessageMappingExceptionHandler handler;

    @Test
    @DisplayName("비즈니스 예외는 그 오류 코드와 실패한 destination을 보낸 사람에게 전송한다")
    void sendBusinessErrorToSender() {
        // when
        handler.handleBusinessException(
                new BusinessException(ChatErrorCode.INVALID_CHAT_CONTENT),
                new MemberPrincipal(MEMBER_ID),
                sentTo(DESTINATION));

        // then
        verify(roomMessageSender).sendError(MEMBER_ID, ChatErrorCode.INVALID_CHAT_CONTENT, DESTINATION);
    }

    @Test
    @DisplayName("본문을 요청 객체로 바꾸지 못하면 INVALID_INPUT_VALUE를 전송한다")
    void sendInvalidInputWhenPayloadCannotBeConverted() {
        // when
        handler.handleInvalidPayload(
                new MessageConversionException("JSON 형식 오류"),
                new MemberPrincipal(MEMBER_ID),
                sentTo(DESTINATION));

        // then
        verify(roomMessageSender).sendError(MEMBER_ID, GlobalErrorCode.INVALID_INPUT_VALUE, DESTINATION);
    }

    @Test
    @DisplayName("예상하지 못한 예외는 INTERNAL_SERVER_ERROR를 전송한다")
    void sendInternalErrorWhenUnexpectedExceptionOccurs() {
        // when
        handler.handleUnexpectedException(
                new IllegalStateException("Kafka 발행 실패"),
                new MemberPrincipal(MEMBER_ID),
                sentTo(DESTINATION));

        // then
        verify(roomMessageSender).sendError(MEMBER_ID, GlobalErrorCode.INTERNAL_SERVER_ERROR, DESTINATION);
    }

    private SimpMessageHeaderAccessor sentTo(String destination) {
        SimpMessageHeaderAccessor headerAccessor = SimpMessageHeaderAccessor.create();
        headerAccessor.setDestination(destination);
        return headerAccessor;
    }
}