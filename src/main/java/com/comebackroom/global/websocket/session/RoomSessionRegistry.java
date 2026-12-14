package com.comebackroom.global.websocket.session;

import com.comebackroom.domain.member.event.MemberWithdrawnEvent;
import com.comebackroom.global.websocket.interceptor.StompAuthChannelInterceptor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.messaging.SessionConnectedEvent;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
public class RoomSessionRegistry {

    // sessionId -> 세션 객체 (연결이 열릴 때 등록)
    private final Map<String, WebSocketSession> sessionsById = new ConcurrentHashMap<>();
    // roomId -> sessionId 묶음 (STOMP 연결 성공 때 등록)
    private final Map<Long, Set<String>> sessionIdsByRoomId = new ConcurrentHashMap<>();


    // 연결이 열릴 때 (Tomcat 스레드)
    public void register(WebSocketSession session) {
        sessionsById.put(session.getId(), session);
    }

    // 연결이 닫힐 때 (Tomcat 스레드)
    public void unregister(WebSocketSession session) {
        sessionsById.remove(session.getId());

        Long roomId = roomIdOf(session);
        if (roomId == null) { // 티켓 인증 전에 닫힌 연결
            return;
        }

        // 묶음에서 빼고, 비면 키까지 삭제
        sessionIdsByRoomId.computeIfPresent(roomId, (id, sessionIds) -> {
            sessionIds.remove(session.getId());
            return sessionIds.isEmpty() ? null : sessionIds;
        });
    }

    // STOMP 연결 성공 (outbound 스레드, CONNECTED 전송 직전에 발행됨)
    @EventListener
    public void onConnected(SessionConnectedEvent event) {
        String sessionId = StompHeaderAccessor.wrap(event.getMessage()).getSessionId();
        WebSocketSession session = sessionId == null ? null : sessionsById.get(sessionId);
        if (session == null) { // 이 리스너가 돌기 전에 사용자가 이미 끊음 (Tomcat 스레드가 먼저 unregister)
            return;
        }

        Long roomId = roomIdOf(session);
        if (roomId == null) {
            log.error("연결 성공 세션에 roomId가 존재하지 않습니다: sessionId={}", sessionId);
            return;
        }

        sessionIdsByRoomId.compute(roomId, (id, sessionIds) -> {
            Set<String> result = sessionIds == null ? ConcurrentHashMap.newKeySet() :sessionIds;
            result.add(sessionId);
            return result;
        });

        // 위에서 세션을 찾은 뒤 - 색인에 넣기 전 사이에 끊겼다면, unregister는 색인을 못 지우고 지나감
        // 한 번 더 확인하고 남은 흔적을 지움
        if (!sessionsById.containsKey(sessionId)) {
            unregister(session);
        }
    }

    // 방의 연결을 모두 닫고 닫은 개수를 돌려준다
    public int closeRoom(Long roomId, CloseStatus status) {
        Set<String> sessionIds = sessionIdsByRoomId.remove(roomId);
        if (sessionIds == null) {
            return 0;
        }

        int closed = 0;
        for (String sessionId : sessionIds) {
            if (closeSession(sessionsById.get(sessionId), status)) {
                closed++;
            }
        }
        return closed;
    }

    @TransactionalEventListener
    public void onMemberWithdrawn(MemberWithdrawnEvent event) {
        for (WebSocketSession session : sessionsById.values()) {
            if (event.memberId().equals(session.getAttributes().get(StompAuthChannelInterceptor.MEMBER_ID_ATTRIBUTE))) {
                closeSession(session, CloseStatus.POLICY_VIOLATION);
            }
        }
    }

    // 받은 쪽의 순회 중 다른 스레드가 맵을 변경할 가능성 존재 -> 복사본 제공
    public Set<Long> roomIds() {
        return Set.copyOf(sessionIdsByRoomId.keySet());
    }

    private boolean closeSession(WebSocketSession session, CloseStatus status) {
        if (session == null || !session.isOpen()) {
            return false;
        }
        try {
            session.close(status);
            return true;
        } catch (IOException | RuntimeException e) {
            log.warn("세션 닫기 실패 sessionId={}", session.getId(), e);
            return false;
        }
    }

    private Long roomIdOf(WebSocketSession session) {
        Object value = session.getAttributes().get(StompAuthChannelInterceptor.ROOM_ID_ATTRIBUTE);
        return value instanceof Long roomId ? roomId : null;
    }


}
