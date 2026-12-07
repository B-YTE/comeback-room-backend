package com.comebackroom.domain.watchingroom.repository;

import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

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

    @Query("""
        SELECT r.id
        FROM WatchingRoom r
        WHERE r.waitingRoomNotifiedAt IS NULL
            AND r.startAt <= :openedBefore
            AND r.startAt > :now
        """)
    List<Long> findRoomIdsToNotifyWaitingRoomOpened(@Param("openedBefore") LocalDateTime openedBefore,
                                                    @Param("now") LocalDateTime now);

    @Modifying
    @Query("""
        UPDATE WatchingRoom r
        SET r.waitingRoomNotifiedAt = :now
        WHERE r.id = :roomId
            AND r.waitingRoomNotifiedAt IS NULL
        """)
    int markWaitingRoomNotified(@Param("roomId") Long roomId,
                                @Param("now") LocalDateTime now);
}
