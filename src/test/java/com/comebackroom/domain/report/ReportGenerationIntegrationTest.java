package com.comebackroom.domain.report;

import com.comebackroom.KafkaTestcontainersConfiguration;
import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.chat.entity.Chat;
import com.comebackroom.domain.chat.repository.ChatRepository;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.reaction.entity.Reaction;
import com.comebackroom.domain.reaction.enums.ReactionType;
import com.comebackroom.domain.reaction.repository.ReactionRepository;
import com.comebackroom.domain.report.entity.PopularScene;
import com.comebackroom.domain.report.entity.ReactionStatistic;
import com.comebackroom.domain.report.entity.Report;
import com.comebackroom.domain.report.entity.TimelineBucket;
import com.comebackroom.domain.report.enums.ReportStatus;
import com.comebackroom.domain.report.handler.RoomClosedActivityHandler;
import com.comebackroom.domain.report.repository.ReportRepository;
import com.comebackroom.domain.watchingroom.entity.RoomParticipant;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.domain.watchingroom.service.RoomLifecycleTransitioner;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.comebackroom.domain.reaction.enums.ReactionType.CLAP;
import static com.comebackroom.domain.reaction.enums.ReactionType.FIRE;
import static com.comebackroom.domain.reaction.enums.ReactionType.HEART;
import static com.comebackroom.domain.reaction.enums.ReactionType.LAUGH;
import static com.comebackroom.domain.reaction.enums.ReactionType.SURPRISED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.awaitility.Awaitility.await;

@Import({TestcontainersConfiguration.class, KafkaTestcontainersConfiguration.class})
@SpringBootTest
@DisplayName("리포트 자동 생성 (PostgreSQL, Kafka)")
class ReportGenerationIntegrationTest {

    private static final int VIDEO_65_SECONDS = 65;
    private static final Duration KAFKA_TIMEOUT = Duration.ofSeconds(20);

    // 65초 영상의 리액션 20개
    private static final List<ReactionAt> REACTIONS_65 = List.of(
            at(HEART, 3), at(LAUGH, 7),                                                        // 0~10: 2
            at(HEART, 21), at(HEART, 22), at(HEART, 25), at(FIRE, 25), at(FIRE, 27),
            at(LAUGH, 28), at(CLAP, 29), at(HEART, 29),                                        // 20~30: 8
            at(SURPRISED, 35),                                                                 // 30~40: 1
            at(FIRE, 40), at(FIRE, 44), at(HEART, 48), at(CLAP, 49),                           // 40~50: 4
            at(HEART, 60), at(HEART, 61), at(LAUGH, 62), at(FIRE, 63), at(HEART, 64));         // 60~65: 5

    @Autowired
    private RoomClosedActivityHandler roomClosedActivityHandler;
    @Autowired
    private RoomLifecycleTransitioner roomLifecycleTransitioner;
    @Autowired
    private ReportRepository reportRepository;
    @Autowired
    private WatchingRoomRepository watchingRoomRepository;
    @Autowired
    private RoomParticipantRepository roomParticipantRepository;
    @Autowired
    private ChatRepository chatRepository;
    @Autowired
    private ReactionRepository reactionRepository;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private Clock clock;

    private List<Member> viewers;
    private WatchingRoom room;

    @BeforeEach
    void setUp() {
        viewers = List.of(saveMember("viewer1"), saveMember("viewer2"), saveMember("viewer3"));

        // 검사 대상 방: 참가 3명, 채팅 10개, 리액션 20개
        room = saveEndedRoom(viewers.get(0));
        viewers.forEach(viewer -> participate(room, viewer));
        for (int i = 0; i < 10; i++) {
            saveChat(room, viewers.get(i % 3), i * 6);
        }
        REACTIONS_65.forEach(reaction -> saveReaction(room, viewers.get(0), reaction));

        // 다른 방: WHERE room_id 조건이 빠지면 숫자가 달라지도록 일부러 섞어 둔다
        WatchingRoom otherRoom = saveEndedRoom(viewers.get(1));
        participate(otherRoom, viewers.get(1));
        saveChat(otherRoom, viewers.get(1), 5);
        saveReaction(otherRoom, viewers.get(1), at(HEART, 5));
        saveReaction(otherRoom, viewers.get(1), at(HEART, 25));
    }

    // 외래키 때문에 자식 테이블부터 지운다
    @AfterEach
    void tearDown() {
        reportRepository.deleteAllInBatch();
        reactionRepository.deleteAllInBatch();
        chatRepository.deleteAllInBatch();
        roomParticipantRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("참가 3명, 채팅 10개, 리액션 20개, 65초 영상의 리포트가 손계산 값과 모두 같다")
    void handle_generatesReportMatchingHandCalculation() {
        // when
        roomClosedActivityHandler.handle(roomClosed(room.getId()));

        // then
        Report report = findReport(room.getId());
        assertThat(report.getStatus()).isEqualTo(ReportStatus.COMPLETED);
        assertThat(report.getTotalParticipants()).isEqualTo(3);
        assertThat(report.getChatCount()).isEqualTo(10);
        assertThat(report.getTotalReactionCount()).isEqualTo(20);
        assertThat(report.getReactionStatistics()).containsExactly(
                new ReactionStatistic(HEART, 9),
                new ReactionStatistic(FIRE, 5),
                new ReactionStatistic(LAUGH, 3),
                new ReactionStatistic(CLAP, 2),
                new ReactionStatistic(SURPRISED, 1));
        assertThat(report.getReactionTimeline()).containsExactly(
                new TimelineBucket(0, 10, 2),
                new TimelineBucket(10, 20, 0),
                new TimelineBucket(20, 30, 8),
                new TimelineBucket(30, 40, 1),
                new TimelineBucket(40, 50, 4),
                new TimelineBucket(50, 60, 0),
                new TimelineBucket(60, 65, 5));
        assertThat(report.getPopularScenes()).containsExactly(
                new PopularScene(1, 20, 30, 100),
                new PopularScene(2, 60, 65, 63),
                new PopularScene(3, 40, 50, 50));
    }

    @Test
    @DisplayName("시작 전에 저장된 대기 채팅은 리포트 채팅 수에 넣지 않는다")
    void handle_excludesWaitingChatsFromChatCount() {
        // given: setUp의 라이브 채팅 10개에 더해, 시작 전 대기 채팅 3개
        for (int i = 0; i < 3; i++) {
            saveWaitingChat(room, viewers.get(i));
        }

        // when
        roomClosedActivityHandler.handle(roomClosed(room.getId()));

        // then: 대기 채팅 3개는 빠지고 라이브 채팅 10개만
        Report report = findReport(room.getId());
        assertThat(report.getStatus()).isEqualTo(ReportStatus.COMPLETED);
        assertThat(report.getChatCount()).isEqualTo(10);
        assertThat(chatRepository.count()).isEqualTo(14); // 저장은 그대로: 이 방 13개 + 다른 방 1개
    }

    @Test
    @DisplayName("통계는 reports 행의 JSONB 배열로 저장되고 키 이름은 응답 필드와 같다")
    void handle_storesStatisticsAsJsonbArrays() {
        // when
        roomClosedActivityHandler.handle(roomClosed(room.getId()));

        // then: 엔티티를 거치지 않고 DB 값을 직접 확인한다
        Map<String, Object> row = jdbcTemplate.queryForMap("""
                SELECT jsonb_typeof(reaction_timeline)        AS timeline_type,
                       jsonb_array_length(reaction_timeline)  AS timeline_length,
                       reaction_timeline -> 6 ->> 'endSecond' AS last_end_second
                FROM reports
                WHERE room_id = ?
                """, room.getId());
        assertThat(row.get("timeline_type")).isEqualTo("array");
        assertThat(row.get("timeline_length")).isEqualTo(7);
        assertThat(row.get("last_end_second")).isEqualTo("65");
    }

    @Test
    @DisplayName("같은 ROOM_CLOSED가 두 번 전달돼도 리포트는 1개이고 두 번째는 아무것도 바꾸지 않는다")
    void handle_twice_keepsSingleReport() {
        // given
        RoomActivityMessage message = roomClosed(room.getId());
        roomClosedActivityHandler.handle(message);
        Report first = findReport(room.getId());

        // when: Kafka 재전달을 흉내 낸다
        assertThatCode(() -> roomClosedActivityHandler.handle(message)).doesNotThrowAnyException();

        // then
        assertThat(countReports(room.getId())).isEqualTo(1);
        Report second = findReport(room.getId());
        assertThat(second.getId()).isEqualTo(first.getId());
        assertThat(second.getCreatedAt()).isEqualTo(first.getCreatedAt());
    }

    @Test
    @DisplayName("리액션이 0개인 방도 COMPLETED이고 타임라인은 모두 0, 인기 장면은 빈 목록이다")
    void handle_roomWithoutReactions() {
        // given
        WatchingRoom quietRoom = saveEndedRoom(viewers.get(2));
        participate(quietRoom, viewers.get(2));

        // when
        roomClosedActivityHandler.handle(roomClosed(quietRoom.getId()));

        // then
        Report report = findReport(quietRoom.getId());
        assertThat(report.getStatus()).isEqualTo(ReportStatus.COMPLETED);
        assertThat(report.getTotalParticipants()).isEqualTo(1);
        assertThat(report.getChatCount()).isZero();
        assertThat(report.getTotalReactionCount()).isZero();
        assertThat(report.getReactionStatistics()).hasSize(5)
                .extracting(ReactionStatistic::count).containsOnly(0);
        assertThat(report.getReactionTimeline()).hasSize(7)
                .extracting(TimelineBucket::reactionCount).containsOnly(0);
        assertThat(report.getPopularScenes()).isEmpty();
    }

    @Test
    @DisplayName("집계 도중 서버가 죽어 GENERATING으로 남은 리포트도 다시 받으면 COMPLETED가 된다")
    void handle_resumesStuckGeneratingReport() {
        // given: start()만 커밋되고 complete() 전에 서버가 죽은 상태를 만든다
        reportRepository.save(Report.generating(room));

        // when: 커밋되지 않은 offset 때문에 같은 메시지가 다시 전달된다
        roomClosedActivityHandler.handle(roomClosed(room.getId()));

        // then
        Report report = findReport(room.getId());
        assertThat(report.getStatus()).isEqualTo(ReportStatus.COMPLETED);
        assertThat(report.getTotalReactionCount()).isEqualTo(20);
        assertThat(countReports(room.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("없는 방의 ROOM_CLOSED는 리포트를 만들지 않고 예외 없이 넘어간다")
    void handle_missingRoom() {
        // given
        Long missingRoomId = room.getId() + 100_000;

        // when & then
        assertThatCode(() -> roomClosedActivityHandler.handle(roomClosed(missingRoomId)))
                .doesNotThrowAnyException();
        assertThat(countReports(missingRoomId)).isZero();
    }

    @Test
    @DisplayName("시청방 종료가 커밋되면 Kafka를 거쳐 리포트가 COMPLETED로 생성된다")
    void endRoom_generatesReportThroughKafka() {
        // when: 테스트에서는 스케줄러가 꺼져 있으므로 스케줄러가 부르는 메서드를 직접 호출한다
        boolean ended = roomLifecycleTransitioner.end(room.getId(), LocalDateTime.now(clock));

        // then: 리스너 → Kafka → 컨슈머 → 처리기는 다른 스레드에서 돌기 때문에 기다린다
        assertThat(ended).isTrue();
        await().atMost(KAFKA_TIMEOUT).untilAsserted(() -> {
            Report report = findReport(room.getId());
            assertThat(report.getStatus()).isEqualTo(ReportStatus.COMPLETED);
            assertThat(report.getTotalReactionCount()).isEqualTo(20);
        });
    }

    private Member saveMember(String loginId) {
        return memberRepository.save(
                Member.createLocalMember(loginId, "{bcrypt}encoded-password", loginId + "@example.com"));
    }

    // 10분 전에 시작한 65초 영상 방: 종료 시각이 이미 지났다
    private WatchingRoom saveEndedRoom(Member host) {
        return watchingRoomRepository.save(WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(VIDEO_65_SECONDS)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(LocalDateTime.now(clock).minusMinutes(10))
                .build());
    }

    private void participate(WatchingRoom room, Member member) {
        roomParticipantRepository.save(RoomParticipant.builder().room(room).member(member).build());
    }

    private void saveChat(WatchingRoom room, Member member, int videoPositionSeconds) {
        chatRepository.save(Chat.builder()
                .messageId(UUID.randomUUID().toString())
                .room(room)
                .member(member)
                .videoPositionSeconds(videoPositionSeconds)
                .content("같이 봐요")
                .build());
    }

    // 대기 중 채팅: created_at은 Auditing이 실제 시각으로 채우므로, 저장 후 방 시작 1분 전으로 바꾼다
    private void saveWaitingChat(WatchingRoom room, Member member) {
        Chat chat = chatRepository.save(Chat.builder()
                .messageId(UUID.randomUUID().toString())
                .room(room)
                .member(member)
                .videoPositionSeconds(0)
                .content("곧 시작해요")
                .build());
        jdbcTemplate.update("UPDATE chats SET created_at = ? WHERE id = ?",
                room.getStartAt().minusMinutes(1), chat.getId());
    }

    private void saveReaction(WatchingRoom room, Member member, ReactionAt reaction) {
        reactionRepository.save(Reaction.builder()
                .messageId(UUID.randomUUID().toString())
                .room(room)
                .member(member)
                .type(reaction.type())
                .videoPositionSeconds(reaction.videoPositionSeconds())
                .build());
    }

    private static RoomActivityMessage roomClosed(Long roomId) {
        return RoomActivityMessage.of(roomId, RoomActivityType.ROOM_CLOSED, Map.of());
    }

    // AssertionError를 던져야 await().untilAsserted()가 "아직 없음"으로 보고 다시 시도한다
    private Report findReport(Long roomId) {
        return reportRepository.findByRoomId(roomId)
                .orElseThrow(() -> new AssertionError("리포트가 없습니다. roomId=" + roomId));
    }

    private long countReports(Long roomId) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM reports WHERE room_id = ?", Long.class, roomId);
    }

    private static ReactionAt at(ReactionType type, int videoPositionSeconds) {
        return new ReactionAt(type, videoPositionSeconds);
    }

    private record ReactionAt(ReactionType type, int videoPositionSeconds) {
    }
}