package com.comebackroom.domain.reaction.scheduler;

import com.comebackroom.domain.reaction.ratelimit.ReactionRateLimiter;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
public class ReactionScheduler {

    private final ReactionRateLimiter reactionRateLimiter;

    // 나간 회원의 통이 메모리에 쌓이지 않도록 정리한다
    @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
    public void evictIdleRateLimitBuckets() {
        reactionRateLimiter.evictIdleBuckets();
    }
}
