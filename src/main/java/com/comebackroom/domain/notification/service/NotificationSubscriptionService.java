package com.comebackroom.domain.notification.service;

import com.comebackroom.domain.member.entity.Member;
import com.comebackroom.domain.member.repository.MemberRepository;
import com.comebackroom.domain.notification.dto.response.NotificationSubscriptionResponse;
import com.comebackroom.domain.notification.entity.NotificationSubscription;
import com.comebackroom.domain.notification.exception.NotificationErrorCode;
import com.comebackroom.domain.notification.repository.NotificationSubscriptionRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.exception.WatchingRoomErrorCode;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import com.comebackroom.global.exception.BusinessException;
import org.hibernate.exception.ConstraintViolationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationSubscriptionService {

    private static final String UK_NOTIFICATION_SUBSCRIPTION = "uk_notification_subscriptions_room_id_member_id";

    private final NotificationSubscriptionRepository notificationSubscriptionRepository;
    private final WatchingRoomRepository watchingRoomRepository;
    private final MemberRepository memberRepository;
    private final Clock clock;

    @Transactional
    public NotificationSubscriptionResponse subscribe(Long roomId, Long memberId) {
        WatchingRoom room = getWatchingRoom(roomId);
        // 비공개방도 코드 없이 알림을 신청할 수 있다. 입장 코드는 시청방 참여 API에서 검사한다.
        validateSubscribable(room);
        validateNotSubscribed(roomId, memberId);

        Member member = memberRepository.getReferenceById(memberId);
        NotificationSubscription subscription = NotificationSubscription.builder()
                .room(room)
                .member(member)
                .build();
        saveSubscription(subscription);

        log.info("알림 신청 완료 roomId={}, memberId={}", roomId, memberId);
        return NotificationSubscriptionResponse.of(roomId, true);
    }

    @Transactional(readOnly = true)
    public NotificationSubscriptionResponse getSubscriptionStatus(Long roomId, Long memberId) {
        WatchingRoom room = getWatchingRoom(roomId);
        boolean subscribed = notificationSubscriptionRepository.existsByRoomIdAndMemberId(room.getId(), memberId);

        return NotificationSubscriptionResponse.of(roomId, subscribed);
    }

    private WatchingRoom getWatchingRoom(Long roomId) {
        return watchingRoomRepository.findById(roomId)
                .orElseThrow(() -> new BusinessException(WatchingRoomErrorCode.WATCHING_ROOM_NOT_FOUND));
    }

    private void validateSubscribable(WatchingRoom room) {
        if (!room.isNotificationSubscribable(LocalDateTime.now(clock))) {
            throw new BusinessException(NotificationErrorCode.NOTIFICATION_SUBSCRIPTION_CLOSED);
        }
    }

    private void validateNotSubscribed(Long roomId, Long memberId) {
        if (notificationSubscriptionRepository.existsByRoomIdAndMemberId(roomId, memberId)) {
            throw new BusinessException(NotificationErrorCode.NOTIFICATION_ALREADY_SUBSCRIBED);
        }
    }

    private void saveSubscription(NotificationSubscription subscription) {
        try {
            notificationSubscriptionRepository.saveAndFlush(subscription);
        } catch (DataIntegrityViolationException e) {
            if (isDuplicateSubscription(e)) {
                throw new BusinessException(NotificationErrorCode.NOTIFICATION_ALREADY_SUBSCRIBED);
            }
            throw e;
        }
    }

    private boolean isDuplicateSubscription(DataIntegrityViolationException e) {
        Throwable cause = e.getCause();
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                return UK_NOTIFICATION_SUBSCRIPTION.equalsIgnoreCase(violation.getConstraintName());
            }
            cause = cause.getCause();
        }
        return false;
    }
}
