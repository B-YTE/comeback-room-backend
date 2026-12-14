package com.comebackroom.domain.report;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.report.entity.PopularScene;
import com.comebackroom.domain.report.entity.ReactionStatistic;
import com.comebackroom.domain.report.entity.Report;
import com.comebackroom.domain.report.entity.TimelineBucket;
import com.comebackroom.domain.report.repository.ReportRepository;
import com.comebackroom.domain.watchingroom.entity.RoomParticipant;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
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
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import static com.comebackroom.domain.reaction.enums.ReactionType.CLAP;
import static com.comebackroom.domain.reaction.enums.ReactionType.FIRE;
import static com.comebackroom.domain.reaction.enums.ReactionType.HEART;
import static com.comebackroom.domain.reaction.enums.ReactionType.LAUGH;
import static com.comebackroom.domain.reaction.enums.ReactionType.SURPRISED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.jpa.properties.hibernate.generate_statistics=true",
        "logging.level.org.hibernate.SQL=debug"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("리포트 상세 조회 통합 테스트")
class ReportDetailIntegrationTest {

    private static final String GET_REPORT_URL = "/api/v1/watching-rooms/{roomId}/report";

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenProvider jwtTokenProvider;
    @Autowired private MemberRepository memberRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private RoomParticipantRepository roomParticipantRepository;
    @Autowired private ReportRepository reportRepository;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private Clock clock;

    private Member host;
    private Member viewer;
    private Member outsider;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        now = LocalDateTime.now(clock);
        host = saveMember("host123");
        viewer = saveMember("viewer123");
        outsider = saveMember("outsider123");
    }

    @AfterEach
    void tearDown() {
        reportRepository.deleteAllInBatch();
        roomParticipantRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    // ===== 200 =====

    @Test
    @DisplayName("종료된 공개방의 COMPLETED 리포트를 조회하면 통계 전체를 반환한다")
    void getReportWhenCompleted() throws Exception {
        // given
        WatchingRoom room = saveEndedRoom(true);
        Report report = saveCompletedReport(room);

        // when & then
        mockMvc.perform(get(GET_REPORT_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("REPORT_DETAIL_RETRIEVED"))
                .andExpect(jsonPath("$.data.reportId").value(report.getId()))
                .andExpect(jsonPath("$.data.roomId").value(room.getId()))
                .andExpect(jsonPath("$.data.reportStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.data.totalParticipants").value(3))
                .andExpect(jsonPath("$.data.chatCount").value(10))
                .andExpect(jsonPath("$.data.totalReactionCount").value(20))
                .andExpect(jsonPath("$.data.videoDurationSecond").value(65))
                .andExpect(jsonPath("$.data.reactionStatistics[*].reactionType")
                        .value(contains("HEART", "FIRE", "LAUGH", "CLAP", "SURPRISED")))
                .andExpect(jsonPath("$.data.reactionStatistics[*].count")
                        .value(contains(9, 5, 3, 2, 1)))
                .andExpect(jsonPath("$.data.popularScenes[*].rank").value(contains(1, 2, 3)))
                .andExpect(jsonPath("$.data.popularScenes[0].startSecond").value(20))
                .andExpect(jsonPath("$.data.popularScenes[0].endSecond").value(30))
                .andExpect(jsonPath("$.data.popularScenes[0].score").value(100))
                .andExpect(jsonPath("$.data.reactionTimeline.length()").value(7))
                .andExpect(jsonPath("$.data.reactionTimeline[6].startSecond").value(60))
                .andExpect(jsonPath("$.data.reactionTimeline[6].endSecond").value(65))
                .andExpect(jsonPath("$.data.reactionTimeline[6].reactionCount").value(5))
                .andExpect(jsonPath("$.data.createdAt").exists());
    }

    @Test
    @DisplayName("GENERATING 리포트는 상태만 반환하고 통계 키는 없다")
    void getStatusOnlyWhenGenerating() throws Exception {
        // given
        WatchingRoom room = saveEndedRoom(true);
        Report report = reportRepository.save(Report.generating(room));

        // when & then
        mockMvc.perform(get(GET_REPORT_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("REPORT_DETAIL_RETRIEVED"))
                .andExpect(jsonPath("$.data.reportId").value(report.getId()))
                .andExpect(jsonPath("$.data.roomId").value(room.getId()))
                .andExpect(jsonPath("$.data.reportStatus").value("GENERATING"))
                .andExpect(jsonPath("$.data.totalParticipants").doesNotExist())
                .andExpect(jsonPath("$.data.videoDurationSecond").doesNotExist())
                .andExpect(jsonPath("$.data.reactionTimeline").doesNotExist())
                .andExpect(jsonPath("$.data.createdAt").doesNotExist());
    }

    @Test
    @DisplayName("FAILED 리포트는 상태만 반환한다")
    void getStatusOnlyWhenFailed() throws Exception {
        // given
        WatchingRoom room = saveEndedRoom(true);
        Report report = saveFailedReport(room);

        // when & then
        mockMvc.perform(get(GET_REPORT_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reportId").value(report.getId()))
                .andExpect(jsonPath("$.data.reportStatus").value("FAILED"))
                .andExpect(jsonPath("$.data.totalParticipants").doesNotExist())
                .andExpect(jsonPath("$.data.reactionStatistics").doesNotExist());
    }

    @Test
    @DisplayName("종료됐지만 리포트 행이 없으면 reportId 없이 GENERATING을 반환한다")
    void getGeneratingWhenReportRowMissing() throws Exception {
        // given: 방만 있고 리포트는 저장하지 않는다
        WatchingRoom room = saveEndedRoom(true);

        // when & then
        mockMvc.perform(get(GET_REPORT_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("REPORT_DETAIL_RETRIEVED"))
                .andExpect(jsonPath("$.data.reportId").doesNotExist())
                .andExpect(jsonPath("$.data.roomId").value(room.getId()))
                .andExpect(jsonPath("$.data.reportStatus").value("GENERATING"))
                .andExpect(jsonPath("$.data.totalParticipants").doesNotExist());

        // 조회는 리포트 행을 만들지 않는다
        assertThat(reportRepository.findByRoomId(room.getId())).isEmpty();
    }

    @Test
    @DisplayName("비공개방에 참여 기록이 있으면 조회할 수 있다")
    void getReportWhenParticipantOfPrivateRoom() throws Exception {
        // given
        WatchingRoom room = saveEndedRoom(false);
        participate(room, viewer);
        Report report = saveCompletedReport(room);

        // when & then
        mockMvc.perform(get(GET_REPORT_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reportId").value(report.getId()))
                .andExpect(jsonPath("$.data.reportStatus").value("COMPLETED"));
    }

    @Test
    @DisplayName("비공개방 방장은 참여 기록이 없어도 조회할 수 있다")
    void getReportWhenHostOfPrivateRoom() throws Exception {
        // given: 방장의 참여 기록은 만들지 않는다
        WatchingRoom room = saveEndedRoom(false);
        Report report = saveCompletedReport(room);

        // when & then
        mockMvc.perform(get(GET_REPORT_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(host)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reportId").value(report.getId()))
                .andExpect(jsonPath("$.data.reportStatus").value("COMPLETED"));
    }

    // ===== 403, 404, 409, 401 =====

    @Test
    @DisplayName("비공개방에 참여 기록이 없으면 403을 반환한다")
    void failWhenNotParticipantOfPrivateRoom() throws Exception {
        // given
        WatchingRoom room = saveEndedRoom(false);
        saveCompletedReport(room);

        // when & then
        mockMvc.perform(get(GET_REPORT_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(outsider)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("NOT_WATCHING_ROOM_PARTICIPANT"))
                .andExpect(jsonPath("$.message").value("비공개 시청방은 참여자만 조회할 수 있습니다."));
    }

    @Test
    @DisplayName("존재하지 않는 시청방이면 404를 반환한다")
    void failWhenRoomNotFound() throws Exception {
        mockMvc.perform(get(GET_REPORT_URL, 999_999L)
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("WATCHING_ROOM_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("존재하지 않는 시청방입니다."));
    }

    @Test
    @DisplayName("아직 종료되지 않은 시청방이면 409를 반환한다")
    void failWhenRoomNotEnded() throws Exception {
        // given
        WatchingRoom room = saveLiveRoom(true);

        // when & then
        mockMvc.perform(get(GET_REPORT_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WATCHING_ROOM_NOT_ENDED"))
                .andExpect(jsonPath("$.message").value("아직 종료되지 않은 시청방입니다."));
    }

    @Test
    @DisplayName("종료 전인 비공개방은 참여 기록이 없어도 403보다 409를 먼저 반환한다")
    void failWithNotEndedBeforeAccessCheck() throws Exception {
        // given: 권한도 없고 종료도 안 된 방 → 검사 순서(404 → 409 → 403)를 고정한다
        WatchingRoom room = saveLiveRoom(false);

        // when & then
        mockMvc.perform(get(GET_REPORT_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(outsider)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WATCHING_ROOM_NOT_ENDED"));
    }

    @Test
    @DisplayName("토큰 없이 요청하면 401을 반환한다")
    void failWithoutToken() throws Exception {
        // given
        WatchingRoom room = saveEndedRoom(true);

        // when & then
        mockMvc.perform(get(GET_REPORT_URL, room.getId()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("인증이 필요합니다."));
    }

    // ===== SQL 개수 =====

    @Test
    @DisplayName("비공개방 참여자의 리포트 조회는 SQL 3개로 처리한다")
    void executesThreeQueriesForPrivateRoomParticipant() throws Exception {
        // given
        WatchingRoom room = saveEndedRoom(false);
        participate(room, viewer);
        saveCompletedReport(room);
        Statistics statistics = clearStatistics();

        // when
        mockMvc.perform(get(GET_REPORT_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(viewer)))
                .andExpect(status().isOk());

        // then: 인증 회원 상태 확인 1 + 방과 리포트 조회 1 + 참여 기록 확인 1
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("비공개방 방장의 리포트 조회는 SQL 2개로 처리한다")
    void executesTwoQueriesForPrivateRoomHost() throws Exception {
        // given
        WatchingRoom room = saveEndedRoom(false);
        saveCompletedReport(room);
        Statistics statistics = clearStatistics();

        // when
        mockMvc.perform(get(GET_REPORT_URL, room.getId())
                        .header(HttpHeaders.AUTHORIZATION, bearerToken(host)))
                .andExpect(status().isOk());

        // then: 인증 회원 상태 확인 1 + 방과 리포트 조회 1
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
    }

    // ===== helper =====

    private Member saveMember(String loginId) {
        return memberRepository.save(
                Member.createLocalMember(loginId, "{bcrypt}encoded-password", loginId + "@example.com"));
    }

    // 10분 전에 시작한 65초 영상 방: 종료 시각이 이미 지났다
    private WatchingRoom saveEndedRoom(boolean isPublic) {
        return saveRoom(isPublic, now.minusMinutes(10), 65);
    }

    // 10초 전에 시작한 240초 영상 방: 아직 진행 중이다
    private WatchingRoom saveLiveRoom(boolean isPublic) {
        return saveRoom(isPublic, now.minusSeconds(10), 240);
    }

    private WatchingRoom saveRoom(boolean isPublic, LocalDateTime startAt, int videoDurationSeconds) {
        return watchingRoomRepository.save(WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(videoDurationSeconds)
                .maxParticipants(100)
                .isPublic(isPublic)
                .privateCode(isPublic ? null : "102030")
                .startAt(startAt)
                .build());
    }

    private Report saveCompletedReport(WatchingRoom room) {
        Report report = Report.generating(room);
        report.complete(3, 10, 20,
                List.of(new ReactionStatistic(HEART, 9), new ReactionStatistic(FIRE, 5),
                        new ReactionStatistic(LAUGH, 3), new ReactionStatistic(CLAP, 2),
                        new ReactionStatistic(SURPRISED, 1)),
                List.of(new PopularScene(1, 20, 30, 100), new PopularScene(2, 60, 65, 63),
                        new PopularScene(3, 40, 50, 50)),
                List.of(new TimelineBucket(0, 10, 2), new TimelineBucket(10, 20, 0),
                        new TimelineBucket(20, 30, 8), new TimelineBucket(30, 40, 1),
                        new TimelineBucket(40, 50, 4), new TimelineBucket(50, 60, 0),
                        new TimelineBucket(60, 65, 5)));
        return reportRepository.save(report);
    }

    private Report saveFailedReport(WatchingRoom room) {
        Report report = Report.generating(room);
        report.fail();
        return reportRepository.save(report);
    }

    private void participate(WatchingRoom room, Member member) {
        roomParticipantRepository.save(RoomParticipant.builder().room(room).member(member).build());
    }

    private String bearerToken(Member member) {
        return "Bearer " + jwtTokenProvider.createAccessToken(member.getId());
    }

    // given에서 실행한 INSERT를 세지 않도록 요청 직전에 0으로 맞춘다
    private Statistics clearStatistics() {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        return statistics;
    }
}
