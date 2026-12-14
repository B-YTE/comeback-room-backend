package com.comebackroom.domain.report.service;

import com.comebackroom.domain.chat.repository.ChatRepository;
import com.comebackroom.domain.reaction.repository.ReactionRepository;
import com.comebackroom.domain.report.calculator.ReactionAnalysis;
import com.comebackroom.domain.report.calculator.ReactionReportCalculator;
import com.comebackroom.domain.report.entity.Report;
import com.comebackroom.domain.report.repository.ReportRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReportGenerationService {

    private final ReportRepository reportRepository;
    private final WatchingRoomRepository watchingRoomRepository;
    private final RoomParticipantRepository roomParticipantRepository;
    private final ChatRepository chatRepository;
    private final ReactionRepository reactionRepository;

    // 1. 집계할 차례인지 판단하고 처음 받은 방이면 GENERATING으로 저장한다
    @Transactional
    public boolean start(Long roomId) {
        Optional<Report> found = reportRepository.findByRoomId(roomId);
        if (found.isPresent()) {
            return shouldRegenerate(roomId, found.get());
        }

        Optional<WatchingRoom> room = watchingRoomRepository.findById(roomId);
        if (room.isEmpty()) {
            log.info("삭제된 시청방이라 리포트를 만들지 않습니다. roomId={}", roomId);
            return false;
        }

        // room_id unique 위반은 잡지 않고 던진다 → 재시도 때 위의 findByRoomId가 찾는다
        reportRepository.save(Report.generating(room.get()));
        return true;
    }

    // 2. 집계 → 계산 → COMPLETED. 예외가 나면 이 트랜잭션 전체가 롤백된다
    // 대기 중 채팅은 채팅 수에서 뺀다
    @Transactional
    public void complete(Long roomId) {
        Report report = reportRepository.findByRoomId(roomId)
                .orElseThrow(() -> new IllegalStateException("집계할 리포트가 없습니다. roomId=" + roomId));
        WatchingRoom room = report.getRoom();
        int videoDurationSeconds = report.getRoom().getVideoDurationSeconds();

        int totalParticipants = Math.toIntExact(roomParticipantRepository.countByRoomId(roomId));
        int chatCount = Math.toIntExact(
                chatRepository.countByRoomIdAndCreatedAtGreaterThanEqual(roomId, room.getStartAt()));
        ReactionAnalysis analysis = ReactionReportCalculator.analyze(
                reactionRepository.countByTypeInRoom(roomId),
                reactionRepository.countBySecondInRoom(roomId),
                videoDurationSeconds);

        report.complete(totalParticipants, chatCount, analysis.totalReactionCount(),
                analysis.reactionStatistics(), analysis.popularScenes(), analysis.reactionTimeline());
    }

    // 3. 집계 실패를 기록한다. 그사이 완료된 리포트는 건드리지 않는다
    @Transactional
    public void fail(Long roomId) {
        reportRepository.findByRoomId(roomId)
                .filter(report -> !report.isCompleted())
                .ifPresent(Report::fail);
    }

    // GENERATING이나 FAILED면 다시 집계한다
    private boolean shouldRegenerate(Long roomId, Report report) {
        if (report.isCompleted()) {
            log.info("이미 완료된 리포트라 건너뜁니다. roomId={}, reportId={}", roomId, report.getId());
            return false;
        }
        log.info("완료되지 않은 리포트를 다시 집계합니다. roomId={}, reportId={}, status={}",
                roomId, report.getId(), report.getStatus());
        return true;
    }
}
