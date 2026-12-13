package com.comebackroom.domain.reaction.repository;

import com.comebackroom.domain.reaction.entity.Reaction;
import com.comebackroom.domain.report.dto.query.ReactionSecondCount;
import com.comebackroom.domain.report.dto.query.ReactionTypeCount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ReactionRepository extends JpaRepository<Reaction, Long> {

    // message_id가 이미 있으면 예외 없이 건너뛴다
    @Modifying
    @NativeQuery("""
        INSERT INTO reactions (message_id, room_id, member_id, reaction_type, video_position_seconds, created_at)
        VALUES (:messageId, :roomId, :memberId, :reactionType, :videoPositionSeconds, :createdAt)
        ON CONFLICT (message_id) DO NOTHING
        """)
    int insertIfAbsent(String messageId, Long roomId, Long memberId, String reactionType,
                       int videoPositionSeconds, LocalDateTime createdAt);

    // 방의 리액션을 종류별로 센다
    @Query("""
        SELECT NEW com.comebackroom.domain.report.dto.query.ReactionTypeCount(r.type, COUNT(r))
        FROM Reaction r
        WHERE r.room.id = :roomId
        GROUP BY r.type
        """)
    List<ReactionTypeCount> countByTypeInRoom(@Param("roomId") Long roomId);

    // 방의 리액션을 재생 위치(초)별로 센다
    @Query("""
        SELECT NEW com.comebackroom.domain.report.dto.query.ReactionSecondCount(r.videoPositionSeconds, COUNT(r))
        FROM Reaction r
        WHERE r.room.id = :roomId
        GROUP BY r.videoPositionSeconds
        ORDER BY r.videoPositionSeconds
        """)
    List<ReactionSecondCount> countBySecondInRoom(@Param("roomId") Long roomId);
}
