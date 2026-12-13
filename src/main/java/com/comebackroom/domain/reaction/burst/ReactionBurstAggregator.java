package com.comebackroom.domain.reaction.burst;

import com.comebackroom.domain.reaction.entity.Reaction;
import com.comebackroom.domain.reaction.enums.ReactionType;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// 접수된 리액션을 방별, 종류별로 세어 두었다가 스케줄러가 꺼내 가면 비운다.
@Component
public class ReactionBurstAggregator {

    private final ConcurrentHashMap<Long, EnumMap<ReactionType, Integer>> pending = new ConcurrentHashMap<>();

    // 같은 방에 대한 compute는 한 번에 하나씩 실행됨므로 람다 안에서 EnumMAp을 고쳐도 안전하다
    public void add(Long roomId, ReactionType reactionType) {
        pending.compute(roomId, (id, counts) -> {
            EnumMap<ReactionType, Integer> updated =
                    counts == null ? new EnumMap<>(ReactionType.class) : counts;
            updated.merge(reactionType, 1, Integer::sum);
            return updated;
        });
    }

    public Map<Long, Map<ReactionType, Integer>> drain() {
        Map<Long, Map<ReactionType, Integer>> drained = new HashMap<>();
        for (Long roomId : pending.keySet()) {
            EnumMap<ReactionType, Integer> counts = pending.remove(roomId);
            if (counts != null) {
                drained.put(roomId, counts);
            }
        }
        return drained;
    }
}
