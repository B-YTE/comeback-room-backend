package com.comebackroom.global.websocket.handler;

import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.exception.ErrorCode;
import com.comebackroom.global.exception.GlobalErrorCode;
import com.comebackroom.global.security.principal.MemberPrincipal;
import com.comebackroom.global.websocket.message.RoomMessageSender;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.web.bind.annotation.ControllerAdvice;

// @MessageMapping 메서드에서 난 예외를 보낸 사람의 개인 오류 큐(/user/sub/errors)로 보낸다. 연결은 유지된다.
@Slf4j
@ControllerAdvice
@RequiredArgsConstructor
public class MessageMappingExceptionHandler {

    private final RoomMessageSender roomMessageSender;

    // 검증 실패: 방 번호, 채팅 내용, 방 상태 등
    @MessageExceptionHandler(BusinessException.class)
    public void handleBusinessException(BusinessException e,
                                        MemberPrincipal principal,
                                        SimpMessageHeaderAccessor headerAccessor) {
        ErrorCode errorCode = e.getErrorCode();
        log.warn("STOMP 메시지 처리 실패 code={} destination={}",
                errorCode.getCode(), headerAccessor.getDestination());
        sendError(principal, errorCode, headerAccessor);
    }

    // 본문을 요청 객체로 바꾸지 못함: JSON 형식 오류, 빈 본문
    public void handleInvalidPayload(Exception e,
                                     MemberPrincipal principal,
                                     SimpMessageHeaderAccessor headerAccessor) {
        log.warn("STOMP 본문 변환 실패 destination={} type={}",
                headerAccessor.getDestination(), e.getClass().getSimpleName());
        sendError(principal, GlobalErrorCode.INVALID_INPUT_VALUE, headerAccessor);
    }

    // 예상하지 못한 예외: Kafka 발행 실패 등
    @MessageExceptionHandler(Exception.class)
    public void handleUnexpectedException(Exception e,
                                          MemberPrincipal principal,
                                          SimpMessageHeaderAccessor headerAccessor) {
        log.error("STOMP 메시지 처리 중 예상치 못한 예외 destination={}", headerAccessor.getDestination(), e);
        sendError(principal, GlobalErrorCode.INTERNAL_SERVER_ERROR, headerAccessor);
    }

    private void sendError(MemberPrincipal principal, ErrorCode errorCode, SimpMessageHeaderAccessor headerAccessor) {
        roomMessageSender.sendError(principal.memberId(), errorCode, headerAccessor.getDestination());
    }
}
