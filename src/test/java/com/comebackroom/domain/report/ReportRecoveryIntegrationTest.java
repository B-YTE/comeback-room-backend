package com.comebackroom.domain.report;

import com.comebackroom.KafkaTestcontainersConfiguration;
import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.report.entity.Report;
import com.comebackroom.domain.report.enums.ReportStatus;
import com.comebackroom.domain.report.repository.ReportRepository;
import com.comebackroom.domain.report.scheduler.ReportRecoveryScheduler;
import com.comebackroom.domain.watchingroom.entity.RoomParticipant;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@Import({TestcontainersConfiguration.class, KafkaTestcontainersConfiguration.class})
@SpringBootTest
@DisplayName("리포트 누락 복구 (PostgreSQL, Kafka)")
class ReportRecoveryIntegrationTest {

    private static final Duration KAFKA_TIMEOUT = Duration.ofSeconds(20);

    @Autowired private ReportRecoveryScheduler reportRecoveryScheduler;
    @Autowired private ReportRepository reportRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private RoomParticipantRepository roomParticipantRepository;
    @Autowired private MemberRepository memberRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private Clock clock;

    private Member host;
    private Member viewer;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        now = LocalDateTime.now(clock);
        host = saveMember("host123");
        viewer = saveMember("viewer123");
    }

    @AfterEach
    void tearDown() {
        reportRepository.deleteAllInBatch();
        roomParticipantRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("종료 발행이 유실된 방은 복구 스케줄러가 다시 발행해 리포트가 COMPLETED로 생성된다")
    void recoversRoomWithoutReport() {
        // given: 종료 이벤트 없이 ENDED로 저장 → 커밋 후 발행이 유실된 상황과 같다
        WatchingRoom room = saveEndedRoom(now.minusMinutes(10));
        participate(room, host);
        participate(room, viewer);

        // when
        reportRecoveryScheduler.recoverMissingReports();
        reportRecoveryScheduler.recoverMissingReports();

        // then
        await().atMost(KAFKA_TIMEOUT).untilAsserted(() -> {
            Report report = findReport(room.getId());
            assertThat(report.getStatus()).isEqualTo(ReportStatus.COMPLETED);
            assertThat(report.getTotalParticipants()).isEqualTo(2);
        });
        assertThat(countReports(room.getId())).isEqualTo(1);
    }

    @Test
    @DisplayName("GENERATING에 멈춘 리포트도 다시 집계해 같은 행이 COMPLETED가 된다")
    void recoversStuckGeneratingReport() {
        // given: 10분 전에 GENERATING으로 만들어진 뒤 멈춘 리포트
        WatchingRoom room = saveEndedRoom(now.minusMinutes(10));
        participate(room, viewer);
        Report stuck = reportRepository.save(Report.generating(room));
        jdbcTemplate.update("UPDATE reports SET created_at = ? WHERE id = ?",
                now.minusMinutes(10), stuck.getId());

        // when
        reportRecoveryScheduler.recoverMissingReports();

        // then: 새 행을 만들지 않고 같은 행을 완료한다
        await().atMost(KAFKA_TIMEOUT).untilAsserted(() -> {
            Report report = findReport(room.getId());
            assertThat(report.getId()).isEqualTo(stuck.getId());
            assertThat(report.getStatus()).isEqualTo(ReportStatus.COMPLETED);
            assertThat(report.getTotalParticipants()).isEqualTo(1);
        });
        assertThat(countReports(room.getId())).isEqualTo(1);
    }

    private Member saveMember(String loginId) {
        return memberRepository.save(
                Member.createLocalMember(loginId, "{bcrypt}encoded-password", loginId + "@example.com"));
    }

    // 종료 시각이 endedAt인 65초 영상 방을 ENDED 상태로 저장한다
    private WatchingRoom saveEndedRoom(LocalDateTime endedAt) {
        WatchingRoom room = WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(65)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(endedAt.minusSeconds(65))
                .build();
        room.start();
        room.end();
        return watchingRoomRepository.save(room);
    }

    private void participate(WatchingRoom room, Member member) {
        roomParticipantRepository.save(RoomParticipant.builder().room(room).member(member).build());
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
}