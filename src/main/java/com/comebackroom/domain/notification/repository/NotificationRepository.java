package com.comebackroom.domain.notification.repository;

import com.comebackroom.domain.notification.dto.query.NotificationCount;
import com.comebackroom.domain.notification.entity.Notification;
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
}
