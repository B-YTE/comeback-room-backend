package com.comebackroom.domain.notification.sse;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

// 회원별 SSE 연결 보관소
// 서버 메모리에 있어서 서버가 2대 이상이면 서로의 연결을 모른다
@Component
public class SseEmitterStore {

    // key: memberId, value: 그 회원이 연 연결들 (탭마다 1개)
    private final Map<Long, Set<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public void save(Long memberId, SseEmitter emitter) {
        // compute: 이 키의 현재 값 꺼내기 -> 바꾸기 -> 다시 넣기를 한 번에 처리
        emitters.compute(memberId, (id, memberEmitters) -> {
            Set<SseEmitter> target = (memberEmitters != null)
                    ? memberEmitters
                    : ConcurrentHashMap.newKeySet();
            target.add(emitter);
            return target;
        });
    }

    public void remove(Long memberId, SseEmitter emitter) {
        emitters.computeIfPresent(memberId, (id, memberEmitters) -> {
            memberEmitters.remove(emitter);
            return memberEmitters.isEmpty() ? null : memberEmitters;
        });
    }

    public List<SseEmitter> findByMemberId(Long memberId) {
        return List.copyOf(emitters.getOrDefault(memberId, Set.of()));
    }

    public void forEach(BiConsumer<Long, SseEmitter> action) {
        emitters.forEach((memberId, memberEmitters) ->
                memberEmitters.forEach(emitter -> action.accept(memberId, emitter)));
    }
}
