package com.comebackroom.domain.notification;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.notification.exception.NotificationErrorCode;
import com.comebackroom.domain.notification.repository.NotificationSubscriptionRepository;
import com.comebackroom.domain.notification.service.NotificationSubscriptionService;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.exception.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@DisplayName("알림 신청 동시성 테스트")
public class NotificationSubscriptionConcurrencyTest {

    private static final int THREAD_COUNT = 10;

    @Autowired private NotificationSubscriptionService notificationSubscriptionService;
    @Autowired private MemberRepository memberRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private NotificationSubscriptionRepository notificationSubscriptionRepository;
    @Autowired private Clock clock;

    private Member subscriber;
    private WatchingRoom room;

    @BeforeEach
    void setUp() {
        Member host = memberRepository.save(
                Member.createLocalMember("host1234", "{bcrypt}encoded-password", "host@example.com"));
        subscriber = memberRepository.save(
                Member.createLocalMember("subscriber1", "{bcrypt}encoded-password", "subscriber@example.com"));
        room = watchingRoomRepository.save(WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(240)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(LocalDateTime.now(clock).plusHours(1))
                .build());
    }

    @AfterEach
    void tearDown() {
        notificationSubscriptionRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("같은 회원이 동시에 10번 신청해도 신청은 1개만 저장된다")
    void subscribeConcurrentlyBySameMember() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
        CountDownLatch ready = new CountDownLatch(THREAD_COUNT);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ErrorCode>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < THREAD_COUNT; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        notificationSubscriptionService.subscribe(room.getId(), subscriber.getId());
                        return null;
                    } catch (BusinessException e) {
                        return e.getErrorCode();
                    }
                }));
            }
            ready.await();
            start.countDown();

            int success = 0;
            int alreadySubscribed = 0;
            for (Future<ErrorCode> future : futures) {
                ErrorCode errorCode = future.get(10, TimeUnit.SECONDS);
                if (errorCode == null) {
                    success++;
                } else if (errorCode == NotificationErrorCode.NOTIFICATION_ALREADY_SUBSCRIBED) {
                    alreadySubscribed++;
                }
            }

            assertThat(notificationSubscriptionRepository.count()).isEqualTo(1);
            assertThat(success).isEqualTo(1);
            assertThat(alreadySubscribed).isEqualTo(9);
        } finally {
            executor.shutdown();
        }
    }
}
