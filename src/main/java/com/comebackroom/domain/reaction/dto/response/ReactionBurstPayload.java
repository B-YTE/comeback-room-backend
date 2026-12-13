package com.comebackroom.domain.reaction.dto.response;

import com.comebackroom.domain.reaction.enums.ReactionType;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

// REACTION_BURST의 payload
public record ReactionBurstPayload(
        Map<ReactionType, Integer> counts
) {
    public static ReactionBurstPayload from(Map<ReactionType, Integer> counted) {
        EnumMap<ReactionType, Integer> counts = new EnumMap<>(ReactionType.class);
        for (ReactionType type : ReactionType.values()) {
            counts.put(type, counted.getOrDefault(type, 0));
        }
        return new ReactionBurstPayload(Collections.unmodifiableMap(counts));
    }
}
