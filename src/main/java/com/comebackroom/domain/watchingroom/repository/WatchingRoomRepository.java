package com.comebackroom.domain.watchingroom.repository;

import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

public interface WatchingRoomRepository extends JpaRepository<WatchingRoom, Long> {
    @Query("""
        SELECT count(r) FROM WatchingRoom r
        WHERE r.host.id = :hostId
          AND r.endedAt > :now
          AND r.status <> ENDED
        """)
    long countNotEndedByHost(
            @Param("hostId") Long hostId,
            @Param("now") LocalDateTime now
    );

    @Query("""
        SELECT count(r) > 0 FROM WatchingRoom r
        WHERE r.host.id = :hostId
            AND r.startAt < :newEndAt
            AND r.endedAt > :newStartAt
            AND r.status <> ENDED
        """)
    boolean existsOverlappingByHost(
            @Param("hostId") Long hostId,
            @Param("newStartAt") LocalDateTime newStartAt,
            @Param("newEndAt") LocalDateTime newEndAt);

}
