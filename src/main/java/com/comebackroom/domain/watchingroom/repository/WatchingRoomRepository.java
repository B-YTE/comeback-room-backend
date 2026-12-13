package com.comebackroom.domain.watchingroom.repository;

import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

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
        SELECT r.id FROM WatchingRoom r
        WHERE r.status = com.comebackroom.domain.watchingroom.enums.RoomStatus.SCHEDULED
            AND r.startAt <= :now
            AND r.endedAt > :now
        ORDER BY r.startAt ASC, r.id ASC
        """)
    List<Long> findStartableRoomIds(@Param("now") LocalDateTime now);

    // 방 하나를 LIVE로 전환
    // JPQL UPDATE는 엔티티를 거치지 않아 @LastModifiedDate가 채워지지 않으므로 updatedAt을 직접 변경
    @Modifying
    @Query("""
        UPDATE WatchingRoom r
        SET r.status = com.comebackroom.domain.watchingroom.enums.RoomStatus.LIVE,
            r.updatedAt = :now
        WHERE r.id = :roomId
            AND r.status = com.comebackroom.domain.watchingroom.enums.RoomStatus.SCHEDULED
            AND r.startAt <= :now
            AND r.endedAt > :now
        """)
    int markLive(@Param("roomId") Long roomId, @Param("now") LocalDateTime now);

    // 종료 처리 후보: 아직 종료 처리가 안 됐고(SCHEDULED, LIVE) 종료 시각이 지난 방
    // SCHEDULED: 시작 처리를 받지 못하고 끝나 버린 방(서버가 꺼져 있던 동안 등)은 바로 ENDED
    @Query("""
        SELECT r.id FROM WatchingRoom r
        WHERE r.status IN (
                com.comebackroom.domain.watchingroom.enums.RoomStatus.SCHEDULED,
                com.comebackroom.domain.watchingroom.enums.RoomStatus.LIVE)
            AND r.endedAt <= :now
        ORDER BY r.endedAt ASC, r.id ASC
        """)
    List<Long> findEndableRoomIds(@Param("now") LocalDateTime now);

    // 방 하나를 ENDED로 전환
    @Modifying
    @Query("""
        UPDATE WatchingRoom r
        SET r.status = com.comebackroom.domain.watchingroom.enums.RoomStatus.ENDED,
            r.updatedAt = :now
        WHERE r.id = :roomId
            AND r.status IN (
                com.comebackroom.domain.watchingroom.enums.RoomStatus.SCHEDULED,
                com.comebackroom.domain.watchingroom.enums.RoomStatus.LIVE)
            AND r.endedAt <= :now
        """)
    int markEnded(@Param("roomId") Long roomId, @Param("now") LocalDateTime now);


    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<WatchingRoom> findWithLockById(Long roomId);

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
