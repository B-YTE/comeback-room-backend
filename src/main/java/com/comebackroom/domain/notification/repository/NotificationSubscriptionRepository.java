package com.comebackroom.domain.notification.repository;

import com.comebackroom.domain.notification.entity.NotificationSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationSubscriptionRepository extends JpaRepository<NotificationSubscription, Long> {

    boolean existsByRoomIdAndMemberId(Long roomId, Long memberId);

    // 삭제될 방의 알림 신청을 한 번에 삭제
    @Modifying
    @Query("""
        DELETE FROM NotificationSubscription s
        WHERE s.room.id = :roomId
        """)
    int deleteAllInRoom(@Param("roomId") Long roomId);
}
