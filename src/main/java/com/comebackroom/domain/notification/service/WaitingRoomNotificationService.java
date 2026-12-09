package com.comebackroom.domain.notification.service;

import com.comebackroom.domain.notification.dto.response.NotificationResponse;
import com.comebackroom.domain.notification.enums.NotificationType;
import com.comebackroom.domain.notification.repository.NotificationRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class WaitingRoomNotificationService {

    private static final long WAITING_ROOM_OPEN_MINUTES = 30;
    private static final NotificationType TYPE = NotificationType.WAITING_ROOM_OPENED;
    private static final String TITLE = "대기방이 생성되었습니다.";
    private static final DateTimeFormatter START_TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final WatchingRoomRepository watchingRoomRepository;
    private final NotificationRepository notificationRepository;

    @Transactional(readOnly = true)
    public List<Long> findRoomIdsToNotify(LocalDateTime now) {
        return watchingRoomRepository.findRoomIdsToNotifyWaitingRoomOpened(
                now.plusMinutes(WAITING_ROOM_OPEN_MINUTES), now);
    }

    @Transactional
    public List<CreatedNotification> createNotifications(Long roomId, LocalDateTime now) {
        if (watchingRoomRepository.markWaitingRoomNotified(roomId, now) == 0) {
            return List.of();
        }

        WatchingRoom room = watchingRoomRepository.findById(roomId).orElseThrow();
        int createdCount = notificationRepository.insertForSubscribers(
                roomId, TYPE.name(), TITLE, content(room),
                room.getVideoTitle(), room.getVideoThumbnailUrl(), now);

        if (createdCount == 0) {
            return List.of();
        }

        return notificationRepository.findAllByRoomIdAndType(roomId, TYPE).stream()
                .map(notification -> new CreatedNotification(
                        notification.getMember().getId(),
                        NotificationResponse.from(notification)))
                .toList();
    }

    private String content(WatchingRoom room) {
        return "[%s] 라이브가 %s에 시작됩니다.".formatted(
                room.getTitle(), room.getStartAt().format(START_TIME_FORMAT));
    }
}
