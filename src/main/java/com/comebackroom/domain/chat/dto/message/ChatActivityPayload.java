package com.comebackroom.domain.chat.dto.message;

import java.util.Map;

// room-activity CHAT 메시지의 payload. Producer와 Consumer가 같은 키 이름을 쓰도록 한곳에 모은다
public record ChatActivityPayload(
        Long memberId,
        String content,
        int videoPositionSeconds
) {
    private static final String MEMBER_ID = "memberId";
    private static final String CONTENT = "content";
    private static final String VIDEO_POSITION_SECONDS = "videoPositionSeconds";

    // Producer: Kafka로 보낼 Map으로 변환
    public Map<String, Object> toMap() {
        return Map.of(
                MEMBER_ID, memberId,
                CONTENT, content,
                VIDEO_POSITION_SECONDS, videoPositionSeconds
        );
    }

    // Consumer: JSON 숫자는 크기에 따라 Integer 또는 Long으로 들어오므로 Number로 받아 변환
    public static ChatActivityPayload from(Map<String, Object> payload) {
        if (payload == null
                || !(payload.get(MEMBER_ID) instanceof Number memberId)
                || !(payload.get(CONTENT) instanceof String content)
                || !(payload.get(VIDEO_POSITION_SECONDS) instanceof Number videoPositionSeconds)) {
            throw new IllegalArgumentException("CHAT payload 형식이 올바르지 않습니다. payload=" + payload);
        }
        return new ChatActivityPayload(memberId.longValue(), content, videoPositionSeconds.intValue());
    }
}
