package com.comebackroom.domain.report.service;

import com.comebackroom.domain.report.dto.query.RoomReport;
import com.comebackroom.domain.report.dto.response.ReportDetailResponse;
import com.comebackroom.domain.report.entity.Report;
import com.comebackroom.domain.report.repository.ReportRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomStatus;
import com.comebackroom.domain.watchingroom.exception.WatchingRoomErrorCode;
import com.comebackroom.domain.watchingroom.repository.RoomParticipantRepository;
import com.comebackroom.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class ReportQueryService {

    private final ReportRepository reportRepository;
    private final RoomParticipantRepository roomParticipantRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public ReportDetailResponse getReport(Long roomId, Long memberId) {
        // 1. SQL: 방 + 리포트. 방이 없으면 404
        RoomReport roomReport = reportRepository.findRoomWithReport(roomId)
                .orElseThrow(() -> new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_FOUND));
        WatchingRoom room = roomReport.room();

        // 2. 종료 전이면 409
        validateEnded(room, LocalDateTime.now(clock));

        // 3. 비공개방이면서 방장이 아닐 때만 SQL
        validateReadable(room, memberId);

        // 4. 리포트 행이 아직 없으면 GENERATING
        Report report = roomReport.report();
        if (report == null) {
            return ReportDetailResponse.notCreatedYet(room);
        }
        return ReportDetailResponse.of(room, report);
    }

    private void validateEnded(WatchingRoom room, LocalDateTime now) {
        if (room.statusAt(now) != RoomStatus.ENDED) {
            throw new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_ENDED);
        }
    }

    // 공개방: 로그인한 누구나 / 비공개방: 방장 또는 참여 기록이 있는 회원
    private void validateReadable(WatchingRoom room, Long memberId) {
        if (room.getIsPublic() || room.isHost(memberId)) {
            return;
        }
        if (!roomParticipantRepository.existsByRoomIdAndMemberId(room.getId(), memberId)) {
            throw new BusinessException(WatchingRoomErrorCode.NOT_WATCHING_ROOM_PARTICIPANT);
        }
    }
}
