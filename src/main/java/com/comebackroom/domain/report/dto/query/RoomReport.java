package com.comebackroom.domain.report.dto.query;

import com.comebackroom.domain.report.entity.Report;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;

// 방과 그 방의 리포트
public record RoomReport(
        WatchingRoom room,
        Report report
) {
}
