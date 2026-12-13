package com.comebackroom.domain.report;

import com.comebackroom.KafkaTestcontainersConfiguration;
import com.comebackroom.TestcontainersConfiguration;
import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.reaction.enums.ReactionType;
import com.comebackroom.domain.reaction.repository.ReactionRepository;
import com.comebackroom.domain.report.dto.query.ReactionSecondCount;
import com.comebackroom.domain.report.dto.query.ReactionTypeCount;
import com.comebackroom.domain.report.entity.PopularScene;
import com.comebackroom.domain.report.entity.Report;
import com.comebackroom.domain.report.enums.ReportStatus;
import com.comebackroom.domain.report.handler.RoomClosedActivityHandler;
import com.comebackroom.domain.report.repository.ReportRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.kafka.RoomActivityMessage;
import com.comebackroom.global.kafka.RoomActivityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

@Import({TestcontainersConfiguration.class, KafkaTestcontainersConfiguration.class})
@SpringBootTest
@DisplayName("리포트 집계 실패와 재시도 (PostgreSQL)")
class ReportGenerationFailureIntegrationTest {

    // 리액션 집계 쿼리만 실패시키려고 이 리포지토리만 가짜로 바꾼다
    @MockitoBean
    private ReactionRepository reactionRepository;

    @Autowired
    private RoomClosedActivityHandler roomClosedActivityHandler;
    @Autowired
    private ReportRepository reportRepository;
    @Autowired
    private WatchingRoomRepository watchingRoomRepository;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private Clock clock;

    private WatchingRoom room;

    @BeforeEach
    void setUp() {
        Member host = memberRepository.save(
                Member.createLocalMember("host1234", "{bcrypt}encoded-password", "host@example.com"));
        room = watchingRoomRepository.save(WatchingRoom.builder()
                .host(host)
                .title("컴백 같이 보기")
                .videoUrl("https://www.youtube.com/watch?v=example")
                .videoTitle("컴백 뮤직비디오")
                .videoThumbnailUrl("https://img.youtube.com/vi/example/0.jpg")
                .videoDurationSeconds(65)
                .maxParticipants(100)
                .isPublic(true)
                .startAt(LocalDateTime.now(clock).minusMinutes(10))
                .build());
    }

    @AfterEach
    void tearDown() {
        reportRepository.deleteAllInBatch();
        watchingRoomRepository.deleteAllInBatch();
        memberRepository.deleteAllInBatch();
    }

    @Test
    @DisplayName("집계 도중 예외가 나면 리포트는 FAILED로 남고 집계 값은 하나도 저장되지 않으며 예외는 다시 던져진다")
    void handle_marksFailedAndRethrows() {
        // given
        given(reactionRepository.countByTypeInRoom(room.getId()))
                .willThrow(new DataAccessResourceFailureException("테스트용 DB 연결 실패"));

        // when & then: 예외가 에러 핸들러까지 올라가야 Kafka가 재시도한다
        assertThatThrownBy(() -> roomClosedActivityHandler.handle(roomClosed(room.getId())))
                .isInstanceOf(DataAccessResourceFailureException.class)
                .hasMessageContaining("테스트용 DB 연결 실패");

        Report report = findReport();
        assertThat(report.getStatus()).isEqualTo(ReportStatus.FAILED);
        // 참가 인원과 채팅 수는 예외 전에 이미 셌지만 집계 트랜잭션이 통째로 롤백돼 남지 않는다
        assertThat(report.getTotalParticipants()).isNull();
        assertThat(report.getChatCount()).isNull();
        assertThat(report.getReactionTimeline()).isNull();
    }

    @Test
    @DisplayName("FAILED로 남은 리포트는 같은 메시지를 다시 받으면 처음부터 집계해 COMPLETED가 된다")
    void handle_retryAfterFailure_completes() {
        // given: 첫 호출은 실패, 두 번째 호출부터는 성공
        given(reactionRepository.countByTypeInRoom(room.getId()))
                .willThrow(new DataAccessResourceFailureException("테스트용 DB 연결 실패"))
                .willReturn(List.of(new ReactionTypeCount(ReactionType.HEART, 2L)));
        given(reactionRepository.countBySecondInRoom(room.getId()))
                .willReturn(List.of(new ReactionSecondCount(12, 2L)));

        RoomActivityMessage message = roomClosed(room.getId());
        assertThatThrownBy(() -> roomClosedActivityHandler.handle(message))
                .isInstanceOf(DataAccessResourceFailureException.class);
        assertThat(findReport().getStatus()).isEqualTo(ReportStatus.FAILED);

        // when: 에러 핸들러가 1초 뒤 같은 메시지를 다시 넘기는 상황을 흉내 낸다
        roomClosedActivityHandler.handle(message);

        // then
        Report report = findReport();
        assertThat(report.getStatus()).isEqualTo(ReportStatus.COMPLETED);
        assertThat(report.getTotalReactionCount()).isEqualTo(2);
        assertThat(report.getPopularScenes()).containsExactly(new PopularScene(1, 10, 20, 100));
    }

    private static RoomActivityMessage roomClosed(Long roomId) {
        return RoomActivityMessage.of(roomId, RoomActivityType.ROOM_CLOSED, Map.of());
    }

    private Report findReport() {
        return reportRepository.findByRoomId(room.getId()).orElseThrow();
    }
}