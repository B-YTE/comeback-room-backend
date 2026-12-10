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
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import static com.comebackroom.domain.notification.enums.NotificationType.ROOM_DELETED;
import static com.comebackroom.domain.notification.enums.NotificationType.ROOM_STARTED;
import static com.comebackroom.domain.notification.enums.NotificationType.WAITING_ROOM_OPENED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
    private static final String VIDEO_TITLE = "컴백 뮤직비디오";
    private static final String THUMBNAIL_URL = "https://img.youtube.com/vi/example/0.jpg";
    private static final String DELETED_TITLE = "[" + ROOM_TITLE + "] 라이브가 삭제되었습니다.";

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

    // ===== 라이브 시작 알림 (기존) =====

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

    // ===== 시청방 삭제 알림 (CBR-129) =====

    @Test
    @DisplayName("방을 삭제하기 전에 이벤트를 발행하면 FK 오류 없이 방이 삭제되고 신청자에게만 ROOM_DELETED 알림이 1개씩 저장된다")
    void notifySubscribersWhenRoomDeleted() {
        // when
        deleteRoomInTransaction(room);

        // then
        assertThat(watchingRoomRepository.existsById(room.getId())).isFalse();
        assertThat(roomDeletedNotifications())
                .extracting(
                        notification -> notification.getMember().getId(),
                        Notification::getRoom,
                        Notification::getTitle,
                        Notification::getContent,
                        Notification::getVideoTitle,
                        Notification::getVideoThumbnailUrl)
                .containsExactlyInAnyOrder(
                        tuple(subscriber1.getId(), null, DELETED_TITLE, "", VIDEO_TITLE, THUMBNAIL_URL),
                        tuple(subscriber2.getId(), null, DELETED_TITLE, "", VIDEO_TITLE, THUMBNAIL_URL));
    }

    @Test
    @DisplayName("삭제된 방의 알림 신청은 지워지고 기존 알림은 room_id만 NULL이 되며 다른 방의 데이터는 그대로다")
    void clearRoomDataWhenRoomDeleted() {
        // given
        Notification waitingNotification = saveWaitingRoomNotification(subscriber1, room);
        WatchingRoom otherRoom = saveRoom(saveMember("host02"), LocalDateTime.now(clock).plusHours(2));
        Member otherSubscriber = saveMember("viewer04");
        subscribe(otherSubscriber, otherRoom);
        Notification otherRoomNotification = saveWaitingRoomNotification(otherSubscriber, otherRoom);

        // when
        deleteRoomInTransaction(room);

        // then
        // 삭제된 방의 신청은 지워지고, 다른 방의 신청은 남는다
        assertThat(isSubscribed(room, subscriber1)).isFalse();
        assertThat(isSubscribed(room, subscriber2)).isFalse();
        assertThat(isSubscribed(otherRoom, otherSubscriber)).isTrue();

        // 기존 대기방 알림은 남고 room_id만 NULL, 다른 방의 알림은 room_id가 그대로다
        assertThat(notificationRepository.existsById(waitingNotification.getId())).isTrue();
        assertThat(roomIdOf(waitingNotification.getId())).isNull();
        assertThat(roomIdOf(otherRoomNotification.getId())).isEqualTo(otherRoom.getId());
    }

    @Test
    @DisplayName("삭제 트랜잭션이 롤백되면 방, 알림 신청, 알림이 모두 그대로다")
    void keepEverythingWhenRoomDeleteRolledBack() {
        // given
        Notification waitingNotification = saveWaitingRoomNotification(subscriber1, room);

        // when
        deleteRoomAndRollback(room);

        // then
        assertThat(watchingRoomRepository.existsById(room.getId())).isTrue();
        assertThat(isSubscribed(room, subscriber1)).isTrue();
        assertThat(isSubscribed(room, subscriber2)).isTrue();
        assertThat(roomDeletedNotifications()).isEmpty();
        assertThat(roomIdOf(waitingNotification.getId())).isEqualTo(room.getId());
    }

    @Test
    @DisplayName("SSE로 연결 중인 신청자는 커밋 후 roomId가 null인 ROOM_DELETED 알림을 받는다")
    void pushRoomDeletedToConnectedSubscriber() throws Exception {
        // given
        MvcResult stream = openStream(subscriber1);

        // when
        deleteRoomInTransaction(room);

        // then
        assertThat(body(stream))
                .contains("event:notification")
                .contains("\"type\":\"ROOM_DELETED\"")
                .contains("\"roomId\":null")
                .contains(DELETED_TITLE);
    }

    @Test
    @DisplayName("삭제 트랜잭션이 롤백되면 SSE로 삭제 알림을 보내지 않는다")
    void doNotPushWhenRoomDeleteRolledBack() throws Exception {
        // given
        MvcResult stream = openStream(subscriber1);

        // when
        deleteRoomAndRollback(room);

        // then
        assertThat(body(stream))
                .contains("event:connect")              // 연결 자체는 정상이었는지 먼저 확인
                .doesNotContain("event:notification");
    }

    @Test
    @DisplayName("트랜잭션 밖에서 삭제 이벤트를 발행하면 예외가 발생하고 아무것도 바뀌지 않는다")
    void failWhenRoomDeletedEventPublishedWithoutTransaction() {
        // when & then
        assertThatThrownBy(() -> eventPublisher.publishEvent(RoomDeletedEvent.from(room)))
                .isInstanceOf(IllegalTransactionStateException.class);

        assertThat(roomDeletedNotifications()).isEmpty();
        assertThat(isSubscribed(room, subscriber1)).isTrue();
        assertThat(isSubscribed(room, subscriber2)).isTrue();
    }

    // ===== 실행 헬퍼 =====

    private void publishInTransaction(Object event) {
        transactionTemplate.executeWithoutResult(status -> eventPublisher.publishEvent(event));
    }

    private void deleteRoomInTransaction(WatchingRoom target) {
        transactionTemplate.executeWithoutResult(status -> deleteRoom(target));
    }

    private void deleteRoomAndRollback(WatchingRoom target) {
        transactionTemplate.executeWithoutResult(status -> {
            deleteRoom(target);
            status.setRollbackOnly();
        });
    }

    // CBR-98 삭제 메서드와 같은 순서: 방 조회 → 이벤트 발행 → 방 삭제 (트랜잭션 안에서 호출해야 한다)
    private void deleteRoom(WatchingRoom target) {
        WatchingRoom managed = watchingRoomRepository.findById(target.getId()).orElseThrow();
        eventPublisher.publishEvent(RoomDeletedEvent.from(managed));
        watchingRoomRepository.delete(managed);
    }

    // ===== 조회 헬퍼 =====

    private List<Long> notifiedMemberIds(NotificationType type) {
        return jdbcTemplate.queryForList(
                "SELECT member_id FROM notifications WHERE room_id = ? AND type = ?",
                Long.class, room.getId(), type.name());
    }

    // ROOM_DELETED는 room_id가 NULL이라 방 id가 아니라 type으로 찾는다
    private List<Notification> roomDeletedNotifications() {
        return notificationRepository.findAll().stream()
                .filter(notification -> notification.getType() == ROOM_DELETED)
                .toList();
    }

    // 엔티티를 거치지 않고 DB에 실제로 저장된 room_id를 읽는다 (NULL이면 null 반환)
    private Long roomIdOf(Long notificationId) {
        return jdbcTemplate.queryForObject(
                "SELECT room_id FROM notifications WHERE id = ?", Long.class, notificationId);
    }

    private boolean isSubscribed(WatchingRoom target, Member member) {
        return notificationSubscriptionRepository.existsByRoomIdAndMemberId(target.getId(), member.getId());
    }

    // ===== 저장 헬퍼 =====

    private Member saveMember(String loginId) {
        return memberRepository.save(
                Member.createLocalMember(loginId, "{bcrypt}encoded-password", loginId + "@example.com"));
    }

    private WatchingRoom saveRoom(Member host, LocalDateTime startAt) {
        return watchingRoomRepository.save(WatchingRoom.builder()
                .host(host)
                .title(ROOM_TITLE)
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle(VIDEO_TITLE)
                .videoThumbnailUrl(THUMBNAIL_URL)
                .videoDurationSeconds(240)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(startAt)
                .build());
    }

    private void subscribe(Member member) {
        subscribe(member, room);
    }

    private void subscribe(Member member, WatchingRoom target) {
        notificationSubscriptionRepository.save(NotificationSubscription.builder()
                .room(target)
                .member(member)
                .build());
    }

    private Notification saveWaitingRoomNotification(Member member, WatchingRoom target) {
        return notificationRepository.save(Notification.builder()
                .member(member)
                .room(target)
                .type(WAITING_ROOM_OPENED)
                .title("대기방이 열렸습니다.")
                .content("")
                .videoTitle(VIDEO_TITLE)
                .videoThumbnailUrl(THUMBNAIL_URL)
                .build());
    }

    // ===== SSE 헬퍼 =====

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