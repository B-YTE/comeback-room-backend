package com.comebackroom.domain.reaction.ratelimit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.comebackroom.domain.reaction.ratelimit.ReactionRateLimitResult.ALLOWED;
import static com.comebackroom.domain.reaction.ratelimit.ReactionRateLimitResult.REJECTED_SILENTLY;
import static com.comebackroom.domain.reaction.ratelimit.ReactionRateLimitResult.REJECTED_WITH_ERROR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

@DisplayName("리액션 송신 제한 (토큰 버킷)")
class ReactionRateLimiterTest {

    private static final Long ROOM_ID = 15L;
    private static final Long MEMBER_ID = 7L;
    private static final int CAPACITY = 10;

    private MutableClock clock;
    private ReactionRateLimiter rateLimiter;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-12T13:32:18Z"));
        rateLimiter = new ReactionRateLimiter(clock);
    }

    @Test
    @DisplayName("가득 찬 통에서는 같은 순간에 10개까지 통과한다")
    void allowUpToCapacityAtOnce() {
        // when
        List<ReactionRateLimitResult> results = acquireTimes(CAPACITY);

        // then
        assertThat(results).hasSize(CAPACITY).containsOnly(ALLOWED);
    }

    @Test
    @DisplayName("같은 순간 11번째 요청은 거절하고 오류를 알린다")
    void rejectWithErrorWhenEmpty() {
        // given
        acquireTimes(CAPACITY);

        // when & then
        assertThat(acquire()).isEqualTo(REJECTED_WITH_ERROR);
    }

    @Test
    @DisplayName("오류를 알린 뒤 1초 안의 거절은 조용히 버린다")
    void rejectSilentlyWithinOneSecondAfterError() {
        // given: 0ms에 통을 다 쓰고 오류를 한 번 알린다
        acquireTimes(CAPACITY);
        acquire();

        // when: 50ms 뒤에는 0.5개만 차 있다
        clock.advance(Duration.ofMillis(50));

        // then
        assertThat(acquire()).isEqualTo(REJECTED_SILENTLY);
    }

    @Test
    @DisplayName("오류를 알린 지 1초가 지나면 다음 거절에서 다시 오류를 알린다")
    void rejectWithErrorAgainAfterOneSecond() {
        // given: 0ms에 통을 다 쓰고 오류를 알린다
        acquireTimes(CAPACITY);
        acquire();

        // when: 1초 뒤 다시 가득 찬 통을 다 쓴다
        clock.advance(Duration.ofSeconds(1));
        acquireTimes(CAPACITY);

        // then
        assertThat(acquire()).isEqualTo(REJECTED_WITH_ERROR);
    }

    @ParameterizedTest(name = "빈 통에서 {0}ms 뒤 → {1}")
    @CsvSource({"99, REJECTED_WITH_ERROR", "100, ALLOWED"})
    @DisplayName("빈 통은 100ms마다 1개씩 다시 채워진다")
    void refillOneTokenEvery100Millis(long elapsedMillis, ReactionRateLimitResult expected) {
        // given
        acquireTimes(CAPACITY);

        // when: 99ms면 0.99개, 100ms면 1개가 찬다
        clock.advance(Duration.ofMillis(elapsedMillis));

        // then
        assertThat(acquire()).isEqualTo(expected);
    }

    @Test
    @DisplayName("오래 쉬어도 통은 10개를 넘게 채워지지 않는다")
    void neverExceedCapacityAfterLongIdle() {
        // given
        acquireTimes(CAPACITY);
        clock.advance(Duration.ofMinutes(10));

        // when
        List<ReactionRateLimitResult> results = acquireTimes(CAPACITY + 1);

        // then
        assertAll(
                () -> assertThat(results.subList(0, CAPACITY)).containsOnly(ALLOWED),
                () -> assertThat(results.get(CAPACITY)).isEqualTo(REJECTED_WITH_ERROR)
        );
    }

    @Test
    @DisplayName("방이나 회원이 다르면 통을 따로 쓴다")
    void separateBucketPerRoomAndMember() {
        // given: 15번 방의 7번 회원이 통을 다 쓴다
        acquireTimes(CAPACITY);

        // when
        ReactionRateLimitResult otherMember = rateLimiter.tryAcquire(ROOM_ID, 8L);
        ReactionRateLimitResult otherRoom = rateLimiter.tryAcquire(16L, MEMBER_ID);
        ReactionRateLimitResult sameMember = acquire();

        // then
        assertAll(
                () -> assertThat(otherMember).isEqualTo(ALLOWED),
                () -> assertThat(otherRoom).isEqualTo(ALLOWED),
                () -> assertThat(sameMember).isEqualTo(REJECTED_WITH_ERROR)
        );
    }

    @Test
    @DisplayName("시계가 뒤로 가도 남은 토큰이 줄어들지 않는다")
    void keepTokensWhenClockGoesBackwards() {
        // given: 5개를 쓰고 5개가 남은 상태에서 시계가 2초 뒤로 간다 (NTP 보정 등)
        acquireTimes(5);
        clock.advance(Duration.ofSeconds(-2));

        // when
        List<ReactionRateLimitResult> results = acquireTimes(6);

        // then: 남은 5개는 그대로 쓸 수 있고, 6번째만 거절된다
        assertAll(
                () -> assertThat(results.subList(0, 5)).containsOnly(ALLOWED),
                () -> assertThat(results.get(5)).isNotEqualTo(ALLOWED)
        );
    }

    @Test
    @DisplayName("정리할 때 다시 가득 차고 오류 간격도 지난 통만 지운다")
    void evictOnlyIdleBuckets() {
        // given: 8번 회원은 1개, 7번 회원은 10개를 쓴다
        rateLimiter.tryAcquire(ROOM_ID, 8L);
        acquireTimes(CAPACITY);

        // when: 100ms 뒤 8번 회원의 통은 다시 가득 차고, 7번 회원의 통에는 1개만 차 있다
        clock.advance(Duration.ofMillis(100));
        rateLimiter.evictIdleBuckets();

        // then: 7번 회원의 통은 남아서, 1개만 쓸 수 있다
        assertThat(rateLimiter.bucketCount()).isEqualTo(1);
        assertThat(acquireTimes(2)).containsExactly(ALLOWED, REJECTED_WITH_ERROR);
    }

    @Test
    @DisplayName("지워진 통의 회원은 다음 요청에서 가득 찬 새 통으로 시작한다")
    void startWithFullBucketAfterEviction() {
        // given: 1개를 쓰고 100ms 뒤 다시 가득 찬 통을 지운다
        acquire();
        clock.advance(Duration.ofMillis(100));
        rateLimiter.evictIdleBuckets();

        // when
        List<ReactionRateLimitResult> results = acquireTimes(CAPACITY + 1);

        // then: 지우지 않았을 때와 결과가 같다 → 정리가 판정을 바꾸지 않는다
        assertAll(
                () -> assertThat(results.subList(0, CAPACITY)).containsOnly(ALLOWED),
                () -> assertThat(results.get(CAPACITY)).isEqualTo(REJECTED_WITH_ERROR)
        );
    }

    @RepeatedTest(20)
    @DisplayName("같은 회원의 요청 50개가 같은 순간 동시에 들어와도 10개만 통과하고 오류는 한 번만 알린다")
    void allowOnlyCapacityUnderConcurrentRequests() throws Exception {
        int threadCount = 50;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ReactionRateLimitResult>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < threadCount; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();      // 모든 스레드가 준비될 때까지 기다렸다가 동시에 출발
                    return acquire();
                }));
            }
            ready.await();
            start.countDown();

            Map<ReactionRateLimitResult, Long> counts = new EnumMap<>(ReactionRateLimitResult.class);
            for (Future<ReactionRateLimitResult> future : futures) {
                counts.merge(future.get(10, TimeUnit.SECONDS), 1L, Long::sum);
            }

            assertAll(
                    () -> assertThat(counts.get(ALLOWED)).isEqualTo(10L),
                    () -> assertThat(counts.get(REJECTED_WITH_ERROR)).isEqualTo(1L),
                    () -> assertThat(counts.get(REJECTED_SILENTLY)).isEqualTo(39L)
            );
        } finally {
            executor.shutdownNow();
        }
    }

    private ReactionRateLimitResult acquire() {
        return rateLimiter.tryAcquire(ROOM_ID, MEMBER_ID);
    }

    private List<ReactionRateLimitResult> acquireTimes(int times) {
        List<ReactionRateLimitResult> results = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            results.add(acquire());
        }
        return results;
    }

    // 테스트에서 시각을 직접 움직이기 위한 시계 (RoomPresenceStoreTest와 같은 방식)
    private static class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            this.now = this.now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
