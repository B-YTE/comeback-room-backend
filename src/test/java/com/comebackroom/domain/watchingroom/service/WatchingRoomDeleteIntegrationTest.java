package com.comebackroom.domain.watchingroom.service;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.chat.entity.Chat;
import com.comebackroom.domain.chat.repository.ChatRepository;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.notification.entity.Notification;
import com.comebackroom.domain.notification.entity.NotificationSubscription;
import com.comebackroom.domain.notification.enums.NotificationType;
import com.comebackroom.domain.notification.listener.RoomNotificationEventListener;
import com.comebackroom.domain.notification.repository.NotificationRepository;
import com.comebackroom.domain.notification.repository.NotificationSubscriptionRepository;
import com.comebackroom.domain.notification.service.RoomNotificationService;
import com.comebackroom.domain.notification.sse.NotificationSseService;
import com.comebackroom.domain.poll.dto.request.VotePollRequest;
import com.comebackroom.domain.poll.entity.Poll;
import com.comebackroom.domain.poll.entity.PollVote;
import com.comebackroom.domain.poll.repository.PollOptionRepository;
import com.comebackroom.domain.poll.repository.PollRepository;
import com.comebackroom.domain.poll.repository.PollVoteRepository;
import com.comebackroom.domain.poll.service.PollService;
import com.comebackroom.domain.reaction.entity.Reaction;
import com.comebackroom.domain.reaction.enums.ReactionType;
import com.comebackroom.domain.reaction.repository.ReactionRepository;
import com.comebackroom.domain.tag.entity.Tag;
import com.comebackroom.domain.tag.repository.TagRepository;
import com.comebackroom.domain.tag.service.TagNormalizer;
import com.comebackroom.domain.tag.service.TagService;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.entity.WatchingRoomTag;
import com.comebackroom.domain.watchingroom.enums.RoomStatus;
import com.comebackroom.domain.watchingroom.exception.WatchingRoomErrorCode;
import com.comebackroom.domain.watchingroom.presence.RoomPresenceStore;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomTagRepository;
import com.comebackroom.domain.watchingroom.youtube.YoutubeVideoResolver;
import com.comebackroom.global.config.JpaConfig;
import com.comebackroom.global.exception.BusinessException;
import com.comebackroom.global.websocket.ticket.WebSocketTicketStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NON_TEST)
@Import({
        TestcontainersConfiguration.class, JpaConfig.class,
        WatchingRoomService.class, WatchingRoomTagService.class, PollService.class, TagNormalizer.class,
        RoomNotificationService.class, RoomNotificationEventListener.class,
        RoomLifecycleTransitioner.class,
        WatchingRoomDeleteIntegrationTest.FixedClockConfig.class
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class WatchingRoomDeleteIntegrationTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 9, 21, 0);

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfig {
        @Bean
        Clock clock() {
            return Clock.fixed(NOW.atZone(KST).toInstant(), KST);
        }
    }

    @MockitoBean
    private RoomPresenceStore presenceStore;
    @MockitoBean
    private WebSocketTicketStore ticketStore;
    @MockitoBean
    private WatchingRoomCreator roomCreator;
    @MockitoBean
    private YoutubeVideoResolver videoResolver;
    @MockitoBean
    private TagService tagService;
    @MockitoBean
    private NotificationSseService notificationSseService;

    @Autowired
    private WatchingRoomService service;
    @Autowired
    private PollService pollService;
    @Autowired
    private WatchingRoomRepository watchingRoomRepository;
    @Autowired
    private WatchingRoomTagRepository watchingRoomTagRepository;
    @Autowired
    private TagRepository tagRepository;
    @Autowired
    private PollRepository pollRepository;
    @Autowired
    private PollOptionRepository pollOptionRepository;
    @Autowired
    private PollVoteRepository pollVoteRepository;
    @Autowired
    private NotificationSubscriptionRepository notificationSubscriptionRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private ChatRepository chatRepository;
    @Autowired
    private ReactionRepository reactionRepository;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private RoomLifecycleTransitioner transitioner;
    @Autowired
    private RoomParticipantRepository roomParticipantRepository;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private Member host;

    @BeforeEach
    void setUp() {
        host = memberRepository.save(
                Member.createLocalMember("userA", "encoded-password", "userA@test.com"));
    }

    @AfterEach
    void tearDown() {
        executor.close();
        chatRepository.deleteAll();
        reactionRepository.deleteAll();
        notificationRepository.deleteAll();
        notificationSubscriptionRepository.deleteAll();
        pollVoteRepository.deleteAll();
        pollOptionRepository.deleteAll();
        pollRepository.deleteAll();
        watchingRoomTagRepository.deleteAll();
        tagRepository.deleteAll();
        roomParticipantRepository.deleteAll();
        watchingRoomRepository.deleteAll();
        memberRepository.deleteAll();
    }

    @Test
    @DisplayName("시작 전 방을 삭제하면 종료된 투표를 포함한 그 방의 투표와 태그가 지워지고, 다른 방과 태그 자체는 그대로다")
    void deleteScheduledRoom_removesOnlyThatRoomsPollsAndTags() {
        // given
        WatchingRoom room = givenRoom();
        WatchingRoom otherRoom = givenRoom();
        givenVote(givenPoll(room, NOW.minusHours(1)));
        givenVote(givenPoll(room, NOW));
        givenVote(givenPoll(otherRoom, NOW));
        Tag tag = tagRepository.save(Tag.builder().name("ive").build());
        givenTagged(room, tag);
        givenTagged(otherRoom, tag);

        // when
        service.deleteRoom(host.getId(), room.getId());

        // then
        assertThat(watchingRoomRepository.existsById(room.getId())).isFalse();
        assertThat(watchingRoomRepository.existsById(otherRoom.getId())).isTrue();
        assertThat(pollRepository.count()).isEqualTo(1);
        assertThat(pollOptionRepository.count()).isEqualTo(2);
        assertThat(pollVoteRepository.count()).isEqualTo(1);
        assertThat(watchingRoomTagRepository.count()).isEqualTo(1);
        assertThat(tagRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("투표 참여가 진행 중일 때 방을 삭제하면 참여가 끝나기를 기다린 뒤 삭제하고, 삭제는 실패하지 않는다")
    void deleteWhileVoteInProgress_waitsForVoteAndSucceeds() {
        // given
        WatchingRoom room = givenRoom();
        Poll poll = givenPoll(room, NOW);
        Long optionId = poll.getPollOptionList().get(0).getId();

        // when
        Future<Void> deletion = transactionTemplate.execute(status -> {
            pollService.votePoll(poll.getId(), host.getId(), new VotePollRequest(optionId));
            Future<Void> pending = executor.submit(() -> {
                service.deleteRoom(host.getId(), room.getId());
                return null;
            });
            awaitRequestBlocked();
            return pending;
        });

        // then
        assertThatCode(() -> deletion.get(5, TimeUnit.SECONDS)).doesNotThrowAnyException();
        assertThat(watchingRoomRepository.existsById(room.getId())).isFalse();
        assertThat(pollVoteRepository.count()).isZero();
    }

    @Test
    @DisplayName("알림 구독과 알림이 남아 있는 시작 전 방도 삭제된다")
    void deleteRoomWithSubscriptionAndNotification_succeeds() {
        // given
        WatchingRoom room = givenRoom();
        notificationSubscriptionRepository.save(
                NotificationSubscription.builder().room(room).member(host).build());
        notificationRepository.save(Notification.builder()
                .member(host)
                .room(room)
                .type(NotificationType.WAITING_ROOM_OPENED)
                .title("IVE 컴백 무대 대기방이 열렸어요")
                .build());

        // when
        service.deleteRoom(host.getId(), room.getId());

        // then
        assertThat(watchingRoomRepository.existsById(room.getId())).isFalse();
    }

    @Test
    @DisplayName("대기방에서 오간 채팅과 리액션이 있어도 시작 전 방을 삭제하면 그 방의 채팅과 리액션까지 함께 지워진다")
    void deleteScheduledRoom_removesChatsAndReactions() {
        // given
        WatchingRoom room = givenRoom();
        WatchingRoom otherRoom = givenRoom();
        givenChat(room);
        givenReaction(room);
        givenChat(otherRoom);
        givenReaction(otherRoom);

        // when
        service.deleteRoom(host.getId(), room.getId());

        // then
        assertThat(watchingRoomRepository.existsById(room.getId())).isFalse();
        assertThat(chatRepository.count()).isEqualTo(1);
        assertThat(reactionRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("시작 처리가 먼저 방을 잡으면 삭제는 기다렸다가 거절되고, 방은 LIVE로 기록과 함께 남는다")
    void startWinsRace_deleteWaitsAndIsRejected() {
        // given
        WatchingRoom room = givenRoomStartingAt(NOW);   // 지금 시작하는 방

        // when
        Future<Void> deletion = transactionTemplate.execute(status -> {
            transitioner.start(room.getId(), Set.of(host.getId()), NOW);
            Future<Void> pending = executor.submit(() -> {
                service.deleteRoom(host.getId(), room.getId());
                return null;
            });
            awaitRequestBlocked();
            return pending;
        });

        // then
        assertThatThrownBy(() -> deletion.get(5, TimeUnit.SECONDS))
                .hasCauseInstanceOf(BusinessException.class)
                .satisfies(e -> assertThat(((BusinessException) e.getCause()).getErrorCode())
                        .isEqualTo(WatchingRoomErrorCode.WATCHING_ROOM_NOT_DELETABLE));
        assertThat(watchingRoomRepository.findById(room.getId()))
                .get().extracting(WatchingRoom::getStatus).isEqualTo(RoomStatus.LIVE);
        assertThat(roomParticipantRepository.countByRoomId(room.getId())).isEqualTo(1L);
    }

    @Test
    @DisplayName("삭제가 먼저 방을 잡으면 시작 처리는 기다렸다가 아무것도 하지 않고, 방은 기록 없이 삭제된다")
    void deleteWinsRace_startWaitsAndDoesNothing() {
        // given
        WatchingRoom room = givenRoomStartingAt(NOW.plusSeconds(1));   // 삭제 시점(NOW)에는 시작 전
        LocalDateTime schedulerNow = room.getStartAt();                 // 시작 처리는 시작 시각에 들어옴

        // when
        Future<Boolean> starting = transactionTemplate.execute(status -> {
            service.deleteRoom(host.getId(), room.getId());
            Future<Boolean> pending = executor.submit(() ->
                    transitioner.start(room.getId(), Set.of(host.getId()), schedulerNow));
            awaitRequestBlocked();
            return pending;
        });

        // then
        assertThatCode(() -> assertThat(starting.get(5, TimeUnit.SECONDS)).isFalse())
                .doesNotThrowAnyException();
        assertThat(watchingRoomRepository.existsById(room.getId())).isFalse();
        assertThat(roomParticipantRepository.count()).isZero();
    }


    // === given ===

    private WatchingRoom givenRoom() {
        return watchingRoomRepository.save(WatchingRoom.builder()
                .host(host)
                .title("IVE 'ATTITUDE' 같이 보는 방")
                .videoUrl("https://youtube.com/watch?v=ive-attitude")
                .videoTitle("IVE 아이브 'ATTITUDE' 무대 교차편집")
                .videoThumbnailUrl("https://img.youtube.com/vi/ive-attitude/hqdefault.jpg")
                .videoDurationSeconds(3600)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(NOW.plusDays(1))
                .build());
    }

    private WatchingRoom givenRoomStartingAt(LocalDateTime startAt) {
        return watchingRoomRepository.save(WatchingRoom.builder()
                .host(host)
                .title("IVE 'ATTITUDE' 같이 보는 방")
                .videoUrl("https://youtube.com/watch?v=ive-attitude")
                .videoTitle("IVE 아이브 'ATTITUDE' 무대 교차편집")
                .videoThumbnailUrl("https://img.youtube.com/vi/ive-attitude/hqdefault.jpg")
                .videoDurationSeconds(3600)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(startAt)
                .build());
    }

    private Poll givenPoll(WatchingRoom room, LocalDateTime createdAt) {
        return pollRepository.save(
                Poll.create(room, "이번 컴백 무대 어땠어?", List.of("최고였다", "좋았다"), createdAt, 5));
    }

    private void givenVote(Poll poll) {
        pollVoteRepository.save(PollVote.builder()
                .poll(poll)
                .member(host)
                .pollOption(poll.getPollOptionList().get(0))
                .build());
    }

    private void givenTagged(WatchingRoom room, Tag tag) {
        watchingRoomTagRepository.save(WatchingRoomTag.builder()
                .room(room)
                .tag(tag)
                .displayName("IVE")
                .build());
    }

    private void givenChat(WatchingRoom room) {
        chatRepository.save(Chat.builder()
                .messageId(UUID.randomUUID().toString())
                .room(room)
                .member(host)
                .content("곧 시작한다!")
                .videoPositionSeconds(10)
                .build());
    }

    private void givenReaction(WatchingRoom room) {
        reactionRepository.save(Reaction.builder()
                .messageId(UUID.randomUUID().toString())
                .room(room)
                .member(host)
                .type(ReactionType.HEART)
                .videoPositionSeconds(0)
                .build());
    }

    // === helper ===

    private void awaitRequestBlocked() {
        await().atMost(Duration.ofSeconds(2)).until(() -> jdbcTemplate.queryForObject(
                "select exists (select 1 from pg_locks where locktype = 'transactionid' and not granted)",
                Boolean.class));
    }
}