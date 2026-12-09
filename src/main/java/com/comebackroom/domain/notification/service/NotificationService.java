package com.comebackroom.domain.notification.service;

import com.comebackroom.domain.notification.dto.query.NotificationCount;
import com.comebackroom.domain.notification.dto.response.NotificationListResponse;
import com.comebackroom.domain.notification.dto.response.NotificationReadAllResponse;
import com.comebackroom.domain.notification.dto.response.NotificationReadResponse;
import com.comebackroom.domain.notification.dto.response.NotificationResponse;
import com.comebackroom.domain.notification.entity.Notification;
import com.comebackroom.domain.notification.exception.NotificationErrorCode;
import com.comebackroom.domain.notification.repository.NotificationRepository;
import com.comebackroom.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private static final long RETENTION_DAYS = 30;

    private final NotificationRepository notificationRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public NotificationListResponse getNotifications(Long memberId, int page, int size) {
        LocalDateTime since = retentionStart();
        NotificationCount count = notificationRepository.countByMemberId(memberId, since);

        if ((long) page * size >= count.totalCount()) {
            return NotificationListResponse.of(List.of(), count, page, size);
        }

        Pageable pageable = PageRequest.of(page, size);
        List<Notification> notifications =
                notificationRepository.findPageByMemberId(memberId, since, pageable);

        return NotificationListResponse.of(notifications, count, page, size);
    }

    @Transactional(readOnly = true)
    public List<NotificationResponse> getNotificationsAfter(Long memberId, Long lastEventId) {
        LocalDateTime since = retentionStart();
        return notificationRepository.findAllAfter(memberId, lastEventId, since).stream()
                .map(NotificationResponse::from)
                .toList();
    }

    @Transactional
    public NotificationReadResponse readNotification(Long memberId, Long notificationId) {
        LocalDateTime since = retentionStart();
        int updated = notificationRepository.markAsRead(notificationId, memberId, since);

        if (updated == 0) {
            throw new BusinessException(NotificationErrorCode.NOTIFICATION_NOT_FOUND);
        }

        return new NotificationReadResponse(notificationId, true);
    }

    @Transactional
    public NotificationReadAllResponse readAllNotifications(Long memberId) {
        LocalDateTime since = retentionStart();
        int updatedCount = notificationRepository.markAllAsRead(memberId, since);

        return new NotificationReadAllResponse(updatedCount);
    }

    @Transactional
    public int deleteExpiredNotifications() {
        LocalDateTime since = retentionStart();
        return notificationRepository.deleteAllCreatedBefore(since);
    }

    private LocalDateTime retentionStart() {
        return LocalDateTime.now(clock).minusDays(RETENTION_DAYS);
    }
}
