package com.comebackroom.domain.watchingroom.repository;

import com.comebackroom.domain.watchingroom.dto.query.RoomWithParticipantCount;
import com.comebackroom.domain.watchingroom.entity.RoomParticipant;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface RoomParticipantRepository extends JpaRepository<RoomParticipant, Long> {

    boolean existsByRoomIdAndMemberId(Long roomId, Long memberId);

    @Query("""
        SELECT new com.comebackroom.domain.watchingroom.dto.query.RoomWithParticipantCount(r, COUNT(rp))
        FROM RoomParticipant rp
        JOIN rp.room r
        WHERE r.isPublic = true
            AND r.endedAt <= :now
            AND r.endedAt >= :since
        GROUP BY r.id
        ORDER BY COUNT(rp) DESC, r.endedAt DESC, r.id DESC
        """)
    List<RoomWithParticipantCount> findPopularRooms(
            @Param("now") LocalDateTime now,
            @Param("since") LocalDateTime since,
            Pageable pageable
    );

    @Query("""
        SELECT r
        FROM RoomParticipant rp
        JOIN rp.room r
        WHERE rp.member.id = :memberId
        ORDER BY r.startAt DESC, r.id DESC
    """)
    Page<WatchingRoom> findMyHistories(@Param("memberId") Long memberId, Pageable pageable);

    @Query("""
        SELECT r
        FROM RoomParticipant rp
        JOIN rp.room r
        WHERE rp.member.id = :memberId
            AND r.id IN (
                SELECT t.room.id FROM WatchingRoomTag t
                WHERE t.tag.name IN :names
                GROUP BY t.room.id
                HAVING COUNT(DISTINCT t.tag.name) = :nameCount
            )
        ORDER BY r.startAt DESC, r.id DESC
    """)
    Page<WatchingRoom> findMyHistoriesWithAllTags(
            @Param("memberId") Long memberId,
            @Param("names") List<String> names,
            @Param("nameCount") long nameCount,
            Pageable pageable
    );

    long countByRoomId(Long roomId);
}
