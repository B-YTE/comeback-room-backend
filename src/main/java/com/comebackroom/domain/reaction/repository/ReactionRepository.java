package com.comebackroom.domain.reaction.repository;

import com.comebackroom.domain.reaction.entity.Reaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;

import java.time.LocalDateTime;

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
}
