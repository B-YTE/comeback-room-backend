package com.comebackroom.domain.reaction.dto.message;

import com.comebackroom.domain.reaction.enums.ReactionType;

import java.util.Map;

// room-activity REACTION 메시지의 payload
public record ReactionActivityPayload(
        Long memberId,
        ReactionType reactionType,
        int videoPositionSeconds
) {
    private static final String MEMBER_ID = "memberId";
    private static final String REACTION_TYPE = "reactionType";
    private static final String VIDEO_POSITION_SECONDS = "videoPositionSeconds";

    // Producer: enum 대신 이름을 넣는다 → Consumer가 받는 Map과 모양이 같아진다
    public Map<String, Object> toMap() {
        return Map.of(
                MEMBER_ID, memberId,
                REACTION_TYPE, reactionType.name(),
                VIDEO_POSITION_SECONDS, videoPositionSeconds
        );
    }

    // Consumer
    public static ReactionActivityPayload from(Map<String, Object> payload) {
        if (payload == null
                || !(payload.get(MEMBER_ID) instanceof Number memberId)
                || !(payload.get(REACTION_TYPE) instanceof String reactionType)
                || !(payload.get(VIDEO_POSITION_SECONDS) instanceof Number videoPositionSeconds)) {
            throw new IllegalArgumentException("REACTION payload 형식이 올바르지 않습니다. payload=" + payload);
        }
        return new ReactionActivityPayload(memberId.longValue(), ReactionType.valueOf(reactionType), videoPositionSeconds.intValue());
    }
}
