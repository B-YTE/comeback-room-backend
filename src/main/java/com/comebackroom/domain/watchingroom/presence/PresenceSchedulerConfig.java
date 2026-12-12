package com.comebackroom.domain.watchingroom.presence;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.time.Clock;

@Configuration
public class PresenceSchedulerConfig {

    public static final String PRESENCE_SCHEDULER = "presenceTaskScheduler";
    public static final String PARTICIPANT_COUNT_SCHEDULER = "participantCountTaskScheduler";

    private static final int PRESENCE_POOL_SIZE = 2;
    private static final int PARTICIPANT_COUNT_POOL_SIZE = 1;

    // 끊김 유예, 방 연결 정리
    @Bean(name = PRESENCE_SCHEDULER)
    public ThreadPoolTaskScheduler presenceTaskScheduler(Clock clock) {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(PRESENCE_POOL_SIZE);
        scheduler.setThreadNamePrefix("presence-grace-");
        scheduler.setClock(clock);
        return scheduler;
    }

    // 인원 변경 이벤트 전용
    @Bean(name = PARTICIPANT_COUNT_SCHEDULER)
    public ThreadPoolTaskScheduler participantCountTaskScheduler(Clock clock) {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(PARTICIPANT_COUNT_POOL_SIZE);
        scheduler.setThreadNamePrefix("participant-count-");
        scheduler.setClock(clock);
        return scheduler;
    }
}
