package com.comebackroom.domain.watchingroom.scheduler;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.time.Clock;

@Configuration
public class RoomLifecycleSchedulerConfig {

    public static final String ROOM_LIFECYCLE_SCHEDULER = "roomLifecycleTaskScheduler";
    public static final int ROOM_LIFECYCLE_POOL_SIZE = 1;

    @Bean(name = ROOM_LIFECYCLE_SCHEDULER)
    public ThreadPoolTaskScheduler roomLifeTaskScheduler(Clock clock) {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(ROOM_LIFECYCLE_POOL_SIZE);
        scheduler.setThreadNamePrefix("room-lifecycle-");
        scheduler.setClock(clock);
        return scheduler;
    }
}
