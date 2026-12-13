package com.comebackroom.domain.report.dto.response;

import com.comebackroom.domain.report.entity.PopularScene;
import com.comebackroom.domain.report.entity.ReactionStatistic;
import com.comebackroom.domain.report.entity.Report;
import com.comebackroom.domain.report.entity.TimelineBucket;
import com.comebackroom.domain.report.enums.ReportStatus;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AccessLevel;
import lombok.Builder;

import java.time.LocalDateTime;
import java.util.List;

// COMPLETED가 아니면 상태만 보낸다
@JsonInclude(JsonInclude.Include.NON_NULL)
@Builder(access = AccessLevel.PRIVATE)
public record ReportDetailResponse(
        Long reportId,
        Long roomId,
        ReportStatus reportStatus,
        Integer totalParticipants,
        Integer chatCount,
        Integer totalReactionCount,
        Integer videoDurationSecond,
        List<ReactionStatistic> reactionStatistics,
        List<PopularScene> popularScenes,
        List<TimelineBucket> reactionTimeline,
        LocalDateTime createdAt
) {

    public static ReportDetailResponse of(WatchingRoom room, Report report) {
        if (!report.isCompleted()) {
            return statusOnly(report.getId(), room.getId(), report.getStatus());
        }
        return ReportDetailResponse.builder()
                .reportId(report.getId())
                .roomId(room.getId())
                .reportStatus(report.getStatus())
                .totalParticipants(report.getTotalParticipants())
                .chatCount(report.getChatCount())
                .totalReactionCount(report.getTotalReactionCount())
                .videoDurationSecond(room.getVideoDurationSeconds())
                .reactionStatistics(report.getReactionStatistics())
                .popularScenes(report.getPopularScenes())
                .reactionTimeline(report.getReactionTimeline())
                .createdAt(report.getCreatedAt())
                .build();
    }

    // 방은 끝났지만 reports 행이 아직 없을 때, 곧 생성되므로 GENERATING으로 답한다
    public static ReportDetailResponse notCreatedYet(WatchingRoom room) {
        return statusOnly(null, room.getId(), ReportStatus.GENERATING);
    }

    // GENERATING, FAILED: 통계가 없으므로 프론트가 폴링 여부를 정할 상태만 보낸다
    private static ReportDetailResponse statusOnly(Long reportId, Long roomId, ReportStatus status) {
        return ReportDetailResponse.builder()
                .reportId(reportId)
                .roomId(roomId)
                .reportStatus(status)
                .build();
    }
}
