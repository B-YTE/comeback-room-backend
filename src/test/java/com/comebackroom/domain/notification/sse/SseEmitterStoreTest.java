package com.comebackroom.domain.notification.sse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

@DisplayName("SSE 연결 저장소 테스트")
public class SseEmitterStoreTest {

    private static final Long MEMBER_ID = 1L;
    private static final Long OTHER_MEMBER_ID = 2L;

    // JUnit은 테스트 메서드마다 테스트 클래스 객체를 새로 만든다
    private final SseEmitterStore emitterStore = new SseEmitterStore();

    @Test
    @DisplayName("같은 회원이 탭 2개로 연결하면 연결 2개를 모두 찾는다")
    void saveMultipleTabs() {
        // given
        SseEmitter firstTab = new SseEmitter();
        SseEmitter secondTab = new SseEmitter();

        // when
        emitterStore.save(MEMBER_ID, firstTab);
        emitterStore.save(MEMBER_ID, secondTab);

        // then
        assertThat(emitterStore.findByMemberId(MEMBER_ID)).containsExactlyInAnyOrder(firstTab, secondTab);
    }

    @Test
    @DisplayName("연결 하나를 지우면 같은 회원의 다른 연결은 남는다")
    void removeOnlyGivenEmitter() {
        // given
        SseEmitter firstTab = new SseEmitter();
        SseEmitter secondTab = new SseEmitter();
        emitterStore.save(MEMBER_ID, firstTab);
        emitterStore.save(MEMBER_ID, secondTab);

        // when
        emitterStore.remove(MEMBER_ID, firstTab);

        // then
        assertThat(emitterStore.findByMemberId(MEMBER_ID)).containsExactly(secondTab);
    }

    @Test
    @DisplayName("마지막 연결을 지우면 그 회원의 연결 목록은 비어 있다")
    void removeLastEmitter() {
        // given
        SseEmitter lastTab = new SseEmitter();
        emitterStore.save(MEMBER_ID, lastTab);

        // when
        emitterStore.remove(MEMBER_ID, lastTab);

        // then
        assertThat(emitterStore.findByMemberId(MEMBER_ID)).isEmpty();
    }

    @Test
    @DisplayName("마지막 연결을 지운 뒤 다시 연결하면 새 연결을 찾는다")
    void saveAgainAfterRemovingLastEmitter() {
        // given: 마지막 연결이 지워져 회원 키까지 사라진 상태
        SseEmitter oldTab = new SseEmitter();
        emitterStore.save(MEMBER_ID, oldTab);
        emitterStore.remove(MEMBER_ID, oldTab);

        // when
        SseEmitter newTab = new SseEmitter();
        emitterStore.save(MEMBER_ID, newTab);

        // then
        assertThat(emitterStore.findByMemberId(MEMBER_ID)).containsExactly(newTab);
    }

    @Test
    @DisplayName("연결이 없는 회원은 빈 목록을 반환한다")
    void findByMemberIdWithoutConnection() {
        assertThat(emitterStore.findByMemberId(MEMBER_ID)).isEmpty();
    }

    @Test
    @DisplayName("다른 회원의 연결은 섞이지 않는다")
    void separateMembers() {
        // given
        SseEmitter myTab = new SseEmitter();
        SseEmitter otherTab = new SseEmitter();

        // when
        emitterStore.save(MEMBER_ID, myTab);
        emitterStore.save(OTHER_MEMBER_ID, otherTab);

        // then
        assertThat(emitterStore.findByMemberId(MEMBER_ID)).containsExactly(myTab);
        assertThat(emitterStore.findByMemberId(OTHER_MEMBER_ID)).containsExactly(otherTab);
    }

    @Test
    @DisplayName("forEach는 모든 회원의 모든 연결을 회원 id와 함께 넘긴다")
    void forEachVisitsAllEmitters() {
        // given
        SseEmitter firstTab = new SseEmitter();
        SseEmitter secondTab = new SseEmitter();
        SseEmitter otherTab = new SseEmitter();
        emitterStore.save(MEMBER_ID, firstTab);
        emitterStore.save(MEMBER_ID, secondTab);
        emitterStore.save(OTHER_MEMBER_ID, otherTab);

        // when
        Map<SseEmitter, Long> visited = new HashMap<>();
        emitterStore.forEach((memberId, emitter) -> visited.put(emitter, memberId));

        // then
        assertThat(visited).containsOnly(
                entry(firstTab, MEMBER_ID),
                entry(secondTab, MEMBER_ID),
                entry(otherTab, OTHER_MEMBER_ID));
    }
}
