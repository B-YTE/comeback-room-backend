package com.comebackroom.domain.notification;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.notification.entity.Notification;
import com.comebackroom.domain.notification.entity.NotificationSubscription;
import com.comebackroom.domain.notification.enums.NotificationType;
import com.comebackroom.domain.notification.repository.NotificationRepository;
import com.comebackroom.domain.notification.repository.NotificationSubscriptionRepository;
import com.comebackroom.domain.notification.sse.SseEmitterStore;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.event.RoomDeletedEvent;
import com.comebackroom.domain.watchingroom.event.RoomStartedEvent;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.security.jwt.JwtTokenProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.http.HttpHeaders;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import static com.comebackroom.domain.notification.enums.NotificationType.ROOM_DELETED;
import static com.comebackroom.domain.notification.enums.NotificationType.ROOM_STARTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("시청방 라이브 시작 및 삭제 알림 통합 테스트")
public class RoomNotificationEventIntegrationTest {

    private static final String STREAM_URL = "/api/v1/notifications/stream";
    private static final String ROOM_TITLE = "컴백 같이 보기";

    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private SseEmitterStore emitterStore;
    @Autowired private MemberRepository memberRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private NotificationSubscriptionRepository notificationSubscriptionRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private Clock clock;

    private Member subscriber1;
    private Member subscriber2;
    private WatchingRoom room;

    @BeforeEach
    void setUp() {
        Member host = saveMember("host01");
        subscriber1 = saveMember("viewer01");
        subscriber2 = saveMember("viewer02");
        saveMember("viewer03");
        room = saveRoom(host, LocalDateTime.now(clock).plusHours(1));
        subscribe(subscriber1);
        subscribe(subscriber2);
    }

    @AfterEach
    void tearDown() {
        emitterStore.findByMemberId(subscriber1.getId()).forEach(emitter -> {
            emitter.complete();
            emitterStore.remove(subscriber1.getId(), emitter);
        });
        notificationRepository.deleteAllInBatch();
        notificationSubscriptionRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("라이브 시작 이벤트가 커밋되면 알림 신청자에게만 ROOM_STARTED 알림을 1개씩 저장한다")
    void notifySubscribersWhenRoomStarted() {
        // when
        publishInTransaction(new RoomStartedEvent(room.getId()));

        // then
        assertThat(notifiedMemberIds(ROOM_STARTED))
                .containsExactlyInAnyOrder(subscriber1.getId(), subscriber2.getId());
        assertThat(notificationRepository.findAllByRoomIdAndType(room.getId(), ROOM_STARTED))
                .extracting(Notification::getTitle, Notification::getContent)
                .containsOnly(tuple("라이브가 시작되었습니다.", "[" + ROOM_TITLE + "] 라이브가 시작되었습니다."));
    }

    @Test
    @DisplayName("이벤트를 발행한 트랜잭션이 롤백되면 알림을 저장하지 않는다")
    void doNotNotifyWhenRoomStartRolledBack() {
        // when
        transactionTemplate.executeWithoutResult(status -> {
            eventPublisher.publishEvent(new RoomStartedEvent(room.getId()));
            status.setRollbackOnly();
        });

        // then
        assertThat(notifiedMemberIds(ROOM_STARTED)).isEmpty();
    }

    @Test
    @DisplayName("SSE로 연결 중인 신청자는 ROOM_STARTED 알림을 실시간으로 받는다")
    void pushRoomStartedToConnectedSubscriber() throws Exception {
        // given
        MvcResult stream = openStream(subscriber1);

        // when
        publishInTransaction(new RoomStartedEvent(room.getId()));

        // then
        assertThat(body(stream))
                .contains("event:notification")
                .contains("\"type\":\"ROOM_STARTED\"")
                .contains("[" + ROOM_TITLE + "] 라이브가 시작되었습니다.");
    }

    @Test
    @DisplayName("같은 방의 라이브 시작 이벤트가 두 번 와도 알림은 신청자당 1개다")
    void ignoreDuplicateRoomStartedEvent() {
        // when
        publishInTransaction(new RoomStartedEvent(room.getId()));
        publishInTransaction(new RoomStartedEvent(room.getId()));

        // then
        assertThat(notifiedMemberIds(ROOM_STARTED))
                .containsExactlyInAnyOrder(subscriber1.getId(), subscriber2.getId());
    }

    @Test
    @DisplayName("시청방 삭제 이벤트가 커밋되면 신청자에게 ROOM_DELETED 알림을 저장하고 roomId를 유지한다")
    void notifySubscribersWhenRoomDeleted() {
        // when
        publishInTransaction(new RoomDeletedEvent(room.getId()));

        // then
        assertThat(notifiedMemberIds(ROOM_DELETED))
                .containsExactlyInAnyOrder(subscriber1.getId(), subscriber2.getId());
        assertThat(notificationRepository.findAllByRoomIdAndType(room.getId(), ROOM_DELETED))
                .extracting(Notification::getTitle, Notification::getContent)
                .containsOnly(tuple("[" + ROOM_TITLE + "] 라이브가 삭제되었습니다.", ""));
    }

    private void publishInTransaction(Object event) {
        transactionTemplate.executeWithoutResult(status -> eventPublisher.publishEvent(event));
    }

    private List<Long> notifiedMemberIds(NotificationType type) {
        return jdbcTemplate.queryForList(
                "SELECT member_id FROM notifications WHERE room_id = ? AND type = ?",
                Long.class, room.getId(), type.name());
    }

    private Member saveMember(String loginId) {
        return memberRepository.save(
                Member.createLocalMember(loginId, "{bcrypt}encoded-password", loginId + "@example.com"));
    }

    private WatchingRoom saveRoom(Member host, LocalDateTime startAt) {
        return watchingRoomRepository.save(WatchingRoom.builder()
                .host(host)
                .title(ROOM_TITLE)
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(240)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(startAt)
                .build());
    }

    private void subscribe(Member member) {
        notificationSubscriptionRepository.save(NotificationSubscription.builder()
                .room(room)
                .member(member)
                .build());
    }

    private MvcResult openStream(Member member) throws Exception {
        return mockMvc.perform(get(STREAM_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtTokenProvider.createAccessToken(member.getId()))
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();
    }

    private String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }


}
