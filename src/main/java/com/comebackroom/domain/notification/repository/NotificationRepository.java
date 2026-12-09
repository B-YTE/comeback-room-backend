package com.comebackroom.domain.notification.repository;

import com.comebackroom.domain.notification.dto.query.NotificationCount;
import com.comebackroom.domain.notification.dto.query.NotificationRow;
import com.comebackroom.domain.notification.entity.Notification;
import com.comebackroom.domain.notification.enums.NotificationType;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    @Query("""
        SELECT NEW com.comebackroom.domain.notification.dto.query.NotificationCount(
            COUNT(n),
            COUNT(CASE WHEN n.isRead = false THEN 1 END)
        )
        FROM Notification n
        WHERE n.member.id = :memberId
        AND n.createdAt >= :since
        """)
    NotificationCount countByMemberId(@Param("memberId") Long memberId,
                                      @Param("since") LocalDateTime since);

    @Query("""
        SELECT n
        FROM Notification n
        WHERE n.member.id = :memberId
            AND n.createdAt >= :since
        ORDER BY n.createdAt DESC, n.id DESC
        """)
    List<Notification> findPageByMemberId(@Param("memberId") Long memberId,
                                          @Param("since")LocalDateTime since,
                                          Pageable pageable);

    @Modifying
    @Query("""
        UPDATE Notification n
        SET n.isRead = true
        WHERE n.member.id = :memberId
            AND n.isRead = false
            AND n.createdAt >= :since
        """)
    int markAllAsRead(@Param("memberId") Long memberId,
                      @Param("since") LocalDateTime since);

    @Modifying
    @Query("""
        UPDATE Notification n
        SET n.isRead = true
        WHERE n.id = :notificationId
            AND n.member.id = :memberId
            AND n.createdAt >= :since
        """)
    int markAsRead(@Param("notificationId") Long notificationId,
                   @Param("memberId") Long memberId,
                   @Param("since") LocalDateTime since);

    @Query("""
        SELECT n
        FROM Notification n
        WHERE n.member.id = :memberId
            AND n.id > :lastEventId
            AND n.createdAt >= :since
        ORDER BY n.id ASC
        """)
    List<Notification> findAllAfter(@Param("memberId") Long memberId,
                                    @Param("lastEventId") Long lastEventId,
                                    @Param("since") LocalDateTime since);

    @Modifying
    @Query(nativeQuery = true, value = """
        INSERT INTO notifications
            (member_id, room_id, type, title, content, is_read, video_title, video_thumbnail_url, created_at)
        SELECT s.member_id, s.room_id, :type, :title, :content, false, :videoTitle, :videoThumbnailUrl, :createdAt
        FROM notification_subscriptions s
        WHERE s.room_id = :roomId
        """)
    int insertForSubscribers(@Param("roomId") Long roomId,
                             @Param("type") String type,
                             @Param("title") String title,
                             @Param("content") String content,
                             @Param("videoTitle") String videoTitle,
                             @Param("videoThumbnailUrl") String videoThumbnailUrl,
                             @Param("createdAt") LocalDateTime createdAt);

    // 방금 저장한 알림 조회
    List<Notification> findAllByRoomIdAndType(Long roomId, NotificationType type);

    // 엔티티가 아니라 DTO로 조회한다 → 삭제 트랜잭션의 영속성 컨텍스트에 알림 엔티티를 남기지 않는다
    @Query("""
        SELECT NEW com.comebackroom.domain.notification.dto.query.NotificationRow(
            n.id, n.member.id, n.type, n.title, n.content,
            n.videoTitle, n.videoThumbnailUrl, n.isRead, n.createdAt
        )
        FROM Notification n
        WHERE n.room.id = :roomId
            AND n.type = :type
        ORDER BY n.id ASC
        """)
    List<NotificationRow> findRowsByRoomIdAndType(@Param("roomId") Long roomId,
                                                  @Param("type") NotificationType type);

    @Modifying
    @Query("""
        DELETE FROM Notification n
        WHERE n.createdAt < :threshold
        """)
    int deleteAllCreatedBefore(@Param("threshold") LocalDateTime threshold);

    boolean existsByRoomIdAndType(Long roomId, NotificationType type);

    // 삭제될 방을 가리키는 알림의 room_id를 NULL로 변경
    @Modifying
    @Query("""
        UPDATE Notification n
        SET n.room = null
        WHERE n.room.id = :roomId
        """)
    int clearRoomReference(@Param("roomId") Long roomId);
}
