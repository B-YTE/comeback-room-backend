package com.comebackroom.domain.watchingroom.repository;

import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface WatchingRoomRepository extends WatchingRoomRepositoryCustom, JpaRepository<WatchingRoom, Long> {
    @Query("""
        SELECT count(r) FROM WatchingRoom r
        WHERE r.host.id = :hostId
          AND r.endedAt > :now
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
        """)
    boolean existsOverlappingByHost(
            @Param("hostId") Long hostId,
            @Param("newStartAt") LocalDateTime newStartAt,
            @Param("newEndAt") LocalDateTime newEndAt);

    @Query("""
        SELECT r FROM WatchingRoom r
        WHERE r.host.id = :memberId
        ORDER BY r.startAt DESC, r.id DESC
    """)
    Page<WatchingRoom> findMyRooms(@Param("memberId") Long memberId, Pageable pageable);

    @Query("""
        SELECT r FROM WatchingRoom r
        WHERE r.host.id = :memberId
            AND r.id IN (
                SELECT t.room.id FROM WatchingRoomTag t
                WHERE t.tag.name IN :names
                GROUP BY t.room.id
                HAVING COUNT(DISTINCT t.tag.name) = :nameCount
            )
        ORDER BY r.startAt DESC, r.id DESC
    """)
    Page<WatchingRoom> findMyRoomsWithAllTags(
            @Param("memberId") Long memberId,
            @Param("names") List<String> names,
            @Param("nameCount") long nameCount,
            Pageable pageable
    );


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
