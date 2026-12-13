package com.comebackroom.domain.report;

import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.report.entity.Report;
import com.comebackroom.domain.report.repository.ReportRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomStatus;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
@DisplayName("리포트 복구 대상 조회 쿼리 (PostgreSQL)")
class ReportRecoveryQueryIntegrationTest {

    @Autowired private ReportRepository reportRepository;
    @Autowired private WatchingRoomRepository watchingRoomRepository;
    @Autowired private MemberRepository memberRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private Clock clock;

    private Member host;
    private LocalDateTime now;
    private LocalDateTime threshold; // 스케줄러와 같은 규칙: now - 5분

    @BeforeEach
    void setUp() {
        now = LocalDateTime.now(clock);
        threshold = now.minusMinutes(5);
        host = memberRepository.save(
                Member.createLocalMember("host123", "{bcrypt}encoded-password", "host@example.com"));
    }

    @AfterEach
    void tearDown() {
        reportRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("리포트 행이 없거나 GENERATING에 오래 멈춘 종료 방만 오래 기다린 순서로 찾는다")
    void findsRoomsWithoutReportOrStuckGenerating() {
        // given: 커밋 5 그림의 7개 방 (그림의 12:00 = now)
        WatchingRoom noReport = saveRoom(RoomStatus.ENDED, now.minusMinutes(60));         // 21: 11:00 종료, 행 없음
        WatchingRoom stuckGenerating = saveRoom(RoomStatus.ENDED, now.minusMinutes(50));  // 24: 11:10 종료
        saveGeneratingReport(stuckGenerating, now.minusMinutes(50));                       //     11:10에 GENERATING 생성

        saveRoom(RoomStatus.ENDED, now.minusMinutes(2));                                   // 22: 11:58 종료, 5분 안 지남
        saveRoom(RoomStatus.LIVE, now.minusMinutes(10));                                   // 23: 시각은 지났지만 아직 LIVE
        WatchingRoom recentGenerating = saveRoom(RoomStatus.ENDED, now.minusMinutes(6));   // 25: 11:54 종료
        saveGeneratingReport(recentGenerating, now.minusMinutes(3));                       //     11:57에 GENERATING 생성
        WatchingRoom completed = saveRoom(RoomStatus.ENDED, now.minusMinutes(120));        // 26: 10:00 종료
        saveCompletedReport(completed);
        WatchingRoom failed = saveRoom(RoomStatus.ENDED, now.minusMinutes(90));            // 27: 10:30 종료
        saveFailedReport(failed);

        // when
        List<Long> roomIds = reportRepository.findRoomIdsToRecover(
                threshold, threshold, PageRequest.of(0, 50));

        // then: 21 → 24 (ended_at 오름차순)
        assertThat(roomIds).containsExactly(noReport.getId(), stuckGenerating.getId());
    }

    @Test
    @DisplayName("개수 제한이 있으면 오래 기다린 방부터 그 개수만큼만 반환한다")
    void returnsOldestRoomsWithinLimit() {
        // given: 모두 복구 대상인 방 3개
        WatchingRoom oldest = saveRoom(RoomStatus.ENDED, now.minusMinutes(30));
        WatchingRoom middle = saveRoom(RoomStatus.ENDED, now.minusMinutes(20));
        saveRoom(RoomStatus.ENDED, now.minusMinutes(10));

        // when: 2개만 요청
        List<Long> roomIds = reportRepository.findRoomIdsToRecover(
                threshold, threshold, PageRequest.of(0, 2));

        // then
        assertThat(roomIds).containsExactly(oldest.getId(), middle.getId());
    }

    // 종료 시각이 endedAt이 되도록 65초 영상 방을 만들고, status는 엔티티 메서드로 바꾼다
    private WatchingRoom saveRoom(RoomStatus status, LocalDateTime endedAt) {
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
        if (status == RoomStatus.LIVE || status == RoomStatus.ENDED) {
            room.start(); // SCHEDULED → LIVE
        }
        if (status == RoomStatus.ENDED) {
            room.end();   // LIVE → ENDED
        }
        return watchingRoomRepository.save(room);
    }

    // created_at은 저장할 때 현재 시각으로 자동으로 채워지므로, 과거에 만든 GENERATING은 직접 바꿔 준다
    private void saveGeneratingReport(WatchingRoom room, LocalDateTime createdAt) {
        Report report = reportRepository.save(Report.generating(room));
        jdbcTemplate.update("UPDATE reports SET created_at = ? WHERE id = ?", createdAt, report.getId());
    }

    private void saveCompletedReport(WatchingRoom room) {
        Report report = Report.generating(room);
        report.complete(0, 0, 0, List.of(), List.of(), List.of());
        reportRepository.save(report);
    }

    private void saveFailedReport(WatchingRoom room) {
        Report report = Report.generating(room);
        report.fail();
        reportRepository.save(report);
    }
}