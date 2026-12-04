package com.comebackroom.domain.notification.repository;

import com.comebackroom.domain.notification.entity.NotificationSubscription;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationSubscriptionRepository extends JpaRepository<NotificationSubscription, Long> {

    boolean existsByRoomIdAndMemberId(Long roomId, Long memberId);
}
