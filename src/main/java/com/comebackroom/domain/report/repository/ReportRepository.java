package com.comebackroom.domain.report.repository;

import com.comebackroom.domain.report.dto.query.RoomReport;
import com.comebackroom.domain.report.entity.Report;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ReportRepository extends JpaRepository<Report, Long> {

    Optional<Report> findByRoomId(Long roomId);

    // 방과 그 방의 리포트를 SQL 1번으로 읽는다
    @Query("""
        SELECT new com.comebackroom.domain.report.dto.query.RoomReport(w, r)
        FROM WatchingRoom w
        LEFT JOIN Report r ON r.room = w
        WHERE w.id = :roomId
        """)
    Optional<RoomReport> findRoomWithReport(@Param("roomId") Long roomId);

    @Query("""
        SELECT w.id
        FROM WatchingRoom w
        LEFT JOIN Report r ON r.room = w
        WHERE w.status = com.comebackroom.domain.watchingroom.enums.RoomStatus.ENDED
            AND w.endedAt < :endedBefore
            AND (r.id IS NULL
                    OR (r.status = com.comebackroom.domain.report.enums.ReportStatus.GENERATING
                            AND r.createdAt < :generatingBefore))
        ORDER BY w.endedAt ASC, w.id ASC
        """)
    List<Long> findRoomIdsToRecover(
            @Param("endedBefore")LocalDateTime endedBefore,
            @Param("generatingBefore") LocalDateTime generatingBefore,
            Pageable pageable);
}
