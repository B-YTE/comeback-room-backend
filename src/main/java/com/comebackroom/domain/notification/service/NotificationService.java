package com.comebackroom.domain.notification.service;

import com.comebackroom.domain.notification.dto.query.NotificationCount;
import com.comebackroom.domain.notification.dto.response.NotificationListResponse;
import com.comebackroom.domain.notification.entity.Notification;
import com.comebackroom.domain.notification.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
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
        LocalDateTime since = LocalDateTime.now(clock).minusDays(RETENTION_DAYS);
        NotificationCount count = notificationRepository.countByMemberId(memberId, since);

        if ((long) page * size >= count.totalCount()) {
            return NotificationListResponse.of(List.of(), count, page, size);
        }

        Pageable pageable = PageRequest.of(page, size);
        List<Notification> notifications =
                notificationRepository.findPageByMemberId(memberId, since, pageable);

        return NotificationListResponse.of(notifications, count, page, size);
    }
}
