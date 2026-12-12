package com.comebackroom.global.websocket.handler;

import com.comebackroom.domain.chat.exception.ChatErrorCode;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.exception.GlobalErrorCode;
import com.comebackroom.global.websocket.message.RoomErrorMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.converter.MessageConversionException;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

@DisplayName("STOMP 메시지 처리 예외 핸들러")
class MessageMappingExceptionHandlerTest {

    private static final String DESTINATION = "/pub/watching-rooms/15/chats";

    private final MessageMappingExceptionHandler handler = new MessageMappingExceptionHandler();

    @Test
    @DisplayName("비즈니스 예외는 그 오류 코드와 실패한 destination을 담은 오류 메시지로 바꾼다")
    void convertBusinessException() {
        // when
        RoomErrorMessage error = handler.handleBusinessException(
                new BusinessException(ChatErrorCode.INVALID_CHAT_CONTENT), sentTo(DESTINATION));

        // then
        assertAll(
                () -> assertThat(error.code()).isEqualTo("INVALID_CHAT_CONTENT"),
                () -> assertThat(error.message()).isEqualTo(ChatErrorCode.INVALID_CHAT_CONTENT.getMessage()),
                () -> assertThat(error.destination()).isEqualTo(DESTINATION),
                () -> assertThat(error.timestamp()).isNotNull()
        );
    }

    @Test
    @DisplayName("본문을 요청 객체로 바꾸지 못하면 INVALID_INPUT_VALUE 오류 메시지로 바꾼다")
    void convertUnreadablePayload() {
        // when
        RoomErrorMessage error = handler.handleInvalidPayload(
                new MessageConversionException("JSON 형식 오류"), sentTo(DESTINATION));

        // then
        assertAll(
                () -> assertThat(error.code()).isEqualTo(GlobalErrorCode.INVALID_INPUT_VALUE.getCode()),
                () -> assertThat(error.destination()).isEqualTo(DESTINATION)
        );
    }

    @Test
    @DisplayName("예상하지 못한 예외는 INTERNAL_SERVER_ERROR 오류 메시지로 바꾼다")
    void convertUnexpectedException() {
        // when
        RoomErrorMessage error = handler.handleUnexpectedException(
                new IllegalStateException("Kafka 발행 실패"), sentTo(DESTINATION));

        // then
        assertAll(
                () -> assertThat(error.code()).isEqualTo(GlobalErrorCode.INTERNAL_SERVER_ERROR.getCode()),
                () -> assertThat(error.destination()).isEqualTo(DESTINATION)
        );
    }

    private SimpMessageHeaderAccessor sentTo(String destination) {
        SimpMessageHeaderAccessor headerAccessor = SimpMessageHeaderAccessor.create();
        headerAccessor.setDestination(destination);
        return headerAccessor;
    }
}