package com.comebackroom.domain.notification;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.notification.entity.Notification;
import com.comebackroom.domain.notification.entity.NotificationSubscription;
import com.comebackroom.domain.notification.repository.NotificationRepository;
import com.comebackroom.domain.notification.repository.NotificationSubscriptionRepository;
import com.comebackroom.domain.notification.scheduler.NotificationScheduler;
import com.comebackroom.domain.notification.service.CreatedNotification;
import com.comebackroom.domain.notification.service.WaitingRoomNotificationService;
import com.comebackroom.domain.notification.sse.SseEmitterStore;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.security.jwt.JwtTokenProvider;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.shaded.com.google.common.net.HttpHeaders;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static com.comebackroom.domain.notification.enums.NotificationType.WAITING_ROOM_OPENED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

@SpringBootTest(properties = {
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "logging.level.org.hibernate.SQL=debug"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("대기방 알림 스케줄러 통합 테스트")
public class WaitingRoomNotificationIntegrationTest {

    private static final String STREAM_URL = "/api/v1/notifications/stream";
    private static final int THREAD_COUNT = 2;

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private SseEmitterStore emitterStore;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private NotificationScheduler notificationScheduler;
    @Autowired private WaitingRoomNotificationService waitingRoomNotificationService;
    @Autowired private MemberRepository memberRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private NotificationSubscriptionRepository notificationSubscriptionRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private Clock clock;

    private Member host;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        now = LocalDateTime.now(clock);
        host = memberRepository.save(
                Member.createLocalMember("host1234", "{bcrypt}encoded-password", "host@example.com"));
    }

    @AfterEach
    void tearDown() {
        emitterStore.forEach((memberId, emitter) -> {
            emitter.complete();
            emitterStore.remove(memberId, emitter);
        });
        notificationRepository.deleteAllInBatch();
        notificationSubscriptionRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("대기방이 열린 방의 신청자마다 알림을 1개씩 만들고 신청하지 않은 회원에게는 만들지 않는다")
    void createOneNotificationPerSubscriber() {
        // given
        WatchingRoom room = saveRoom(now.plusMinutes(20));
        Member subscriber1 = saveMember("sub1");
        Member subscriber2 = saveMember("sub2");
        Member notSubscriber = saveMember("nosub");
        subscribe(room, subscriber1);
        subscribe(room, subscriber2);

        // when
        notificationScheduler.sendWaitingRoomOpenedNotifications();

        // then
        assertThat(notifiedMemberIds(room))
                .containsExactlyInAnyOrder(subscriber1.getId(), subscriber2.getId())
                .doesNotContain(notSubscriber.getId());

        Notification saved = notificationRepository.findAll().getFirst();
        assertThat(saved.getType()).isEqualTo(WAITING_ROOM_OPENED);
        assertThat(saved.getContent()).isEqualTo("[%s] 라이브가 %s에 시작됩니다."
                .formatted(room.getTitle(), room.getStartAt().format(DateTimeFormatter.ofPattern("HH:mm"))));
        assertThat(saved.getIsRead()).isFalse();
    }

    @Test
    @DisplayName("스케줄러가 두 번 돌아도 알림은 신청자당 1개다")
    void noDuplicateWhenRunTwice() {
        // given
        WatchingRoom room = saveRoom(now.plusMinutes(20));
        Member subscriber1 = saveMember("sub1");
        Member subscriber2 = saveMember("sub2");
        subscribe(room, subscriber1);
        subscribe(room, subscriber2);

        // when
        notificationScheduler.sendWaitingRoomOpenedNotifications();
        notificationScheduler.sendWaitingRoomOpenedNotifications();

        // then
        assertThat(notifiedMemberIds(room)).hasSize(2);
    }

    @Test
    @DisplayName("시작까지 30분 넘게 남은 방은 보내지 않는다")
    void skipRoomNotYetOpened() {
        // given
        WatchingRoom room = saveRoom(now.plusMinutes(40));
        subscribe(room, saveMember("sub1"));

        // when
        notificationScheduler.sendWaitingRoomOpenedNotifications();

        // then
        assertThat(notifiedMemberIds(room)).isEmpty();
        assertThat(notifiedAt(room)).isNull();
    }

    @Test
    @DisplayName("이미 라이브가 시작된 방은 보내지 않는다")
    void skipRoomAlreadyStarted() {
        // given
        WatchingRoom room = saveRoom(now);
        subscribe(room, saveMember("sub1"));

        // when
        notificationScheduler.sendWaitingRoomOpenedNotifications();

        // then
        assertThat(notifiedMemberIds(room)).isEmpty();
        assertThat(notifiedAt(room)).isNull();
    }

    @Test
    @DisplayName("신청자가 없는 방도 발송 완료 시각을 기록해 다시 조회하지 않는다")
    void markRoomWithoutSubscribers() {
        // given
        WatchingRoom room = saveRoom(now.plusMinutes(20));

        // when
        notificationScheduler.sendWaitingRoomOpenedNotifications();

        // then
        assertThat(notifiedAt(room)).isNotNull();
        assertThat(waitingRoomNotificationService.findRoomIdsToNotify(LocalDateTime.now(clock)))
                .doesNotContain(room.getId());
    }

    @Test
    @DisplayName("SSE로 연결된 신청자는 알림을 실시간으로 받는다")
    void pushToConnectedSubscriber() throws Exception {
        // given
        WatchingRoom room = saveRoom(now.plusMinutes(20));
        Member subscriber = saveMember("sub1");
        subscribe(room, subscriber);
        MvcResult stream = openStream(subscriber);

        // when
        notificationScheduler.sendWaitingRoomOpenedNotifications();

        // then
        Long notificationId = notificationRepository.findAll().getFirst().getId();
        assertThat(body(stream))
                .contains("id:" + notificationId + "\n")
                .contains("event:notification")
                .contains("대기방이 생성되었습니다.");
    }

    @Test
    @DisplayName("신청자가 100명이어도 방 1개를 처리하는 SQL은 4개다")
    void sameQueryCountRegardlessOfSubscribers() {
        // given
        WatchingRoom room = saveRoom(now.plusMinutes(20));
        for (int i = 1; i <= 100; i++) {
            subscribe(room, saveMember("sub" + i));
        }
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        // when
        List<CreatedNotification> created = waitingRoomNotificationService.createNotifications(room.getId(), now);

        // then
        assertThat(created).hasSize(100);
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(4);
    }

    @Test
    @DisplayName("두 실행이 동시에 같은 방을 처리해도 알림은 신청자당 1개다")
    void claimOnceWhenRunConcurrently() throws Exception {
        // given
        WatchingRoom room = saveRoom(now.plusMinutes(20));
        subscribe(room, saveMember("sub1"));
        subscribe(room, saveMember("sub2"));

        ExecutorService executor = Executors.newFixedThreadPool(THREAD_COUNT);
        CountDownLatch ready = new CountDownLatch(THREAD_COUNT);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<List<CreatedNotification>>> futures = new ArrayList<>();

        try {
            // when: 서버 2대가 같은 방을 동시에 처리하는 상황을 흉내 낸다
            for (int i = 0; i < THREAD_COUNT; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return waitingRoomNotificationService.createNotifications(room.getId(), now);
                }));
            }
            ready.await();
            start.countDown();

            int claimed = 0; // 선점에 성공해서 알림을 만든 실행 수
            for (Future<List<CreatedNotification>> future : futures) {
                if (!future.get(10, TimeUnit.SECONDS).isEmpty()) {
                    claimed++;
                }
            }

            // then
            assertThat(claimed).isEqualTo(1);
            assertThat(notifiedMemberIds(room)).hasSize(2);
        } finally {
            executor.shutdown();
        }
    }

    private List<Long> notifiedMemberIds(WatchingRoom room) {
        return jdbcTemplate.queryForList(
                "SELECT member_id FROM notifications WHERE room_id = ? AND type = ?",
                Long.class, room.getId(), WAITING_ROOM_OPENED.name());
    }

    private LocalDateTime notifiedAt(WatchingRoom room) {
        return jdbcTemplate.queryForObject(
                "SELECT waiting_room_notified_at FROM watching_rooms WHERE id = ?",
                LocalDateTime.class, room.getId());
    }

    private WatchingRoom saveRoom(LocalDateTime startAt) {
        return watchingRoomRepository.save(WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(240)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(startAt)
                .build());
    }

    private Member saveMember(String loginId) {
        return memberRepository.save(
                Member.createLocalMember(loginId, "{bcrypt}encoded-password", loginId + "@example.com"));
    }

    private void subscribe(WatchingRoom room, Member member) {
        notificationSubscriptionRepository.save(NotificationSubscription.builder()
                .room(room)
                .member(member)
                .build());
    }

    private MvcResult openStream(Member member) throws Exception {
        return mockMvc.perform(get(STREAM_URL)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(member))
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();
    }

    private String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String bearerToken(Member member) {
        return "Bearer " + jwtTokenProvider.createAccessToken(member.getId());
    }
}
