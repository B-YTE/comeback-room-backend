package com.comebackroom.domain.reaction.ratelimit;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;

// 회원이 한 방에서 보내는 리액션을 토큰 버킷으로 제한한다. (통 10개, 초당 10개씩 채움)
@Component
@RequiredArgsConstructor
public class ReactionRateLimiter {

    // 소수점 오차 없이 계산하려고 토큰 1개를 1,000단위로 나눠 센다
    private static final long TOKEN = 1_000;
    private static final long CAPACITY = 10 * TOKEN; // 최대 10개까지 몰아 보낼 수 있다
    private static final long REFILL_PER_MILLI = 10 * TOKEN / 1_000; // 초당 10개 = 1ms마다 10단위
    private static final long ERROR_INTERVAL_MILLIS = 1_000; // 오류는 1초에 한 번만

    private final Clock clock;
    private final ConcurrentHashMap<Key, Bucket> buckets = new ConcurrentHashMap<>();

    public ReactionRateLimitResult tryAcquire(Long roomId, Long memberId) {
        long now = clock.millis();
        // compute: 같은 키에 대해서는 한 스레드씩만 이 람다를 실행한다
         Bucket bucket = buckets.compute(new Key(roomId, memberId),
                (key, current) -> (current == null ? Bucket.full(now) : current).take(now));
        return bucket.result();
    }

    // 다시 가득 차고 오류 간격도 지난 통은 새 통과 같으므로, 지워도 이후 결과가 달라지지 않는다
    public void evictIdleBuckets() {
        long now = clock.millis();
        buckets.values().removeIf(bucket -> bucket.isIdleAt(now));
    }

    // 테스트에서 정리 결과를 확인하는 용도
    int bucketCount() {
        return buckets.size();
    }

    private record Key(Long roomId, Long memberId) {
    }

    // 값을 바꾸지 않고 매번 새 Bucket을 만든다
    private record Bucket(long tokens, long refilledAt, long errorSentAt, ReactionRateLimitResult result) {

        static Bucket full(long now) {
            return new Bucket(CAPACITY, now, now - ERROR_INTERVAL_MILLIS, ReactionRateLimitResult.ALLOWED);
        }

        Bucket take(long now) {
            long available = tokensAt(now);
            if (available >= TOKEN) {
                return new Bucket(available - TOKEN, now, errorSentAt, ReactionRateLimitResult.ALLOWED);
            }
            if (now - errorSentAt >= ERROR_INTERVAL_MILLIS) {
                return new Bucket(available, now, now, ReactionRateLimitResult.REJECTED_WITH_ERROR);
            }
            return new Bucket(available, now, errorSentAt, ReactionRateLimitResult.REJECTED_SILENTLY);
        }

        boolean isIdleAt(long now) {
            return tokensAt(now) == CAPACITY && now - errorSentAt >= ERROR_INTERVAL_MILLIS;
        }

        private long tokensAt(long now) {
            long elapsed = Math.max(0, now - refilledAt);
            return Math.min(CAPACITY, tokens + elapsed * REFILL_PER_MILLI);
        }
    }
}
