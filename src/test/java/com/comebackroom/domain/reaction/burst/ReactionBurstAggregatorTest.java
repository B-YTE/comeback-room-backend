package com.comebackroom.domain.reaction.burst;

import com.comebackroom.domain.reaction.enums.ReactionType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.comebackroom.domain.reaction.enums.ReactionType.*;
import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("리액션 묶음 집계기")
public class ReactionBurstAggregatorTest {

    private static final Long ROOM_ID = 15L;
    private static final Long OTHER_ROOM_ID = 16L;

    private ReactionBurstAggregator aggregator;

    @BeforeEach
    void setUp() {
        aggregator = new ReactionBurstAggregator();
    }

    @Test
    @DisplayName("방별, 종류별로 센 개수를 꺼낸다")
    void drainCountsPerRoomAndType() {
        // given
        aggregator.add(ROOM_ID, HEART);
        aggregator.add(ROOM_ID, HEART);
        aggregator.add(ROOM_ID, FIRE);
        aggregator.add(OTHER_ROOM_ID, CLAP);

        // when
        Map<Long, Map<ReactionType, Integer>> drained = aggregator.drain();

        // then
        assertThat(drained).containsOnlyKeys(ROOM_ID, OTHER_ROOM_ID);
        assertThat(drained.get(ROOM_ID)).isEqualTo(Map.of(HEART, 2, FIRE, 1));
        assertThat(drained.get(OTHER_ROOM_ID)).isEqualTo(Map.of(CLAP, 1));
    }

    @Test
    @DisplayName("들어온 리액션이 없으면 빈 결과를 돌려준다")
    void drainEmptyWhenNothingAdded() {
        assertThat(aggregator.drain()).isEmpty();
    }

    @Test
    @DisplayName("한 번 꺼낸 개수는 다음에 다시 꺼내지 않는다")
    void doNotDrainSameCountsTwice() {
        // given
        aggregator.add(ROOM_ID, HEART);
        aggregator.drain();

        // when & then
        assertThat(aggregator.drain()).isEmpty();
    }

    @Test
    @DisplayName("꺼낸 뒤 들어온 리액션은 다음 묶음에 들어간다")
    void countAfterDrainGoesToNextBurst() {
        // given
        aggregator.add(ROOM_ID, HEART);
        aggregator.drain();

        // when
        aggregator.add(ROOM_ID, HEART);
        Map<Long, Map<ReactionType, Integer>> next = aggregator.drain();

        // then
        assertThat(next.get(ROOM_ID)).isEqualTo(Map.of(HEART, 1));
    }

    @RepeatedTest(10)
    @DisplayName("여러 스레드가 더하는 동안 계속 꺼내도 꺼낸 개수의 합은 더한 개수와 같다")
    void neverLoseOrDuplicateCountsWhileDraining() throws Exception {
        int threadCount = 8;
        int addsPerThread = 10_000;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount + 1);
        CountDownLatch ready = new CountDownLatch(threadCount + 1);
        CountDownLatch start = new CountDownLatch(1);
        AtomicBoolean adding = new AtomicBoolean(true);
        List<Future<?>> adders = new ArrayList<>();

        try {
            for (int i = 0; i < threadCount; i++) {
                adders.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    for (int n = 0; n < addsPerThread; n++) {
                        aggregator.add(ROOM_ID, HEART);
                    }
                    return null;
                }));
            }
            // 스케줄러 역할: 더하는 동안 계속 꺼내서 합산한다
            Future<Long> drainer = executor.submit(() -> {
                ready.countDown();
                start.await();
                long total = 0;
                while (adding.get()) {
                    total += heartCount(aggregator.drain());
                }
                return total;
            });

            ready.await();
            start.countDown();
            for (Future<?> adder : adders) {
                adder.get(10, TimeUnit.SECONDS);
            }
            adding.set(false);
            long drainedWhileAdding = drainer.get(10, TimeUnit.SECONDS);
            long drainedAfter = heartCount(aggregator.drain()); // 꺼내기가 멈춘 뒤 남은 것

            assertThat(drainedWhileAdding + drainedAfter).isEqualTo((long) threadCount * addsPerThread);
        } finally {
            executor.shutdownNow();
        }
    }

    private long heartCount(Map<Long, Map<ReactionType, Integer>> drained) {
        Map<ReactionType, Integer> counts = drained.get(ROOM_ID);
        return counts == null ? 0 : counts.getOrDefault(HEART, 0);
    }
}
