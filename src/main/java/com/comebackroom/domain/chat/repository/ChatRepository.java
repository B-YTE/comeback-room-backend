package com.comebackroom.domain.chat.repository;

import com.comebackroom.domain.chat.dto.query.ChatRow;
import com.comebackroom.domain.chat.entity.Chat;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface ChatRepository extends JpaRepository<Chat, Long> {

    boolean existsByMessageId(String messageId);

    // cursor보다 id가 큰 채팅을 오래된 순으로 조회한다
    @Query("""
        SELECT NEW com.comebackroom.domain.chat.dto.query.ChatRow(
                c.id, c.member.id, p.nickname, p.profileImageUrl,
                c.content, c.videoPositionSeconds, c.createdAt
        )
        FROM Chat c
        LEFT JOIN Profile p ON p.member.id = c.member.id
        WHERE c.room.id = :roomId
                AND c.id > :cursor
        ORDER BY c.id ASC
        """)
    List<ChatRow> findPageAfter(@Param("roomId") Long roomId,
                                @Param("cursor") long cursor,
                                Pageable pageable);

    // 종료된 방의 다시보기: since 이후에 저장된 채팅만, cursor보다 id가 큰 것을 오래된 순으로 조회한다
    @Query("""
        SELECT NEW com.comebackroom.domain.chat.dto.query.ChatRow(
                c.id, c.member.id, p.nickname, p.profileImageUrl,
                c.content, c.videoPositionSeconds, c.createdAt
        )
        FROM Chat c
        LEFT JOIN Profile p ON p.member.id = c.member.id
        WHERE c.room.id = :roomId
                AND c.id > :cursor
                AND c.createdAt >= :since
        ORDER BY c.id ASC
        """)
    List<ChatRow> findPageAfterSince(@Param("roomId") Long roomId,
                                     @Param("cursor") long cursor,
                                     @Param("since")LocalDateTime since,
                                     Pageable pageable);

    long countByRoomId(Long roomId);

    // 리포트 채팅 수: since 이후에 저장된 채팅만 센다
    long countByRoomIdAndCreatedAtGreaterThanEqual(Long roomId, LocalDateTime since);
}
