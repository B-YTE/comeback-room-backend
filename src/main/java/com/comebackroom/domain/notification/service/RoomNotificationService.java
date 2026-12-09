package com.comebackroom.domain.notification.service;

import com.comebackroom.domain.notification.dto.response.NotificationResponse;
import com.comebackroom.domain.notification.enums.NotificationType;
import com.comebackroom.domain.notification.repository.NotificationRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.repository.WatchingRoomRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class RoomNotificationService {

    private static final String ROOM_STARTED_TITLE = "라이브가 시작되었습니다.";
    private static final String ROOM_STARTED_CONTENT_FORMAT = "[%s] 라이브가 시작되었습니다.";
    private static final String ROOM_DELETED_TITLE_FORMAT = "[%s] 라이브가 삭제되었습니다.";
    private static final String ROOM_DELETED_CONTENT = "";

    private final NotificationRepository notificationRepository;
    private final WatchingRoomRepository watchingRoomRepository;
    private final Clock clock;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<CreatedNotification> createRoomStartedNotifications(Long roomId) {
        WatchingRoom room = findRoom(roomId);
        return createForSubscribers(room, NotificationType.ROOM_STARTED,
                ROOM_STARTED_TITLE,
                ROOM_STARTED_CONTENT_FORMAT.formatted(room.getTitle()));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<CreatedNotification> createRoomDeletedNotifications(Long roomId) {
        WatchingRoom room = findRoom(roomId);
        return createForSubscribers(room, NotificationType.ROOM_DELETED,
                ROOM_DELETED_TITLE_FORMAT.formatted(room.getTitle()),
                ROOM_DELETED_CONTENT);
    }

    private WatchingRoom findRoom(Long roomId) {
        return watchingRoomRepository.findById(roomId)
                .orElseThrow(() -> new IllegalStateException("알림을 보낼 시청방이 없습니다. roomId=" + roomId));
    }

    private List<CreatedNotification> createForSubscribers(WatchingRoom room, NotificationType type,
                                                           String title, String content) {
        // 1. 같은 방, 같은 종류 알림이 이미 있으면 건너뛰기
        if (notificationRepository.existsByRoomIdAndType(room.getId(), type)) {
            log.warn("이미 저장된 시청방 알림이라 건너뜀 roomId={} type={}", room.getId(), type);
            return List.of();
        }

        // 2. 신청자에게 일괄 저장
        int createdCount = notificationRepository.insertForSubscribers(room.getId(), type.name(), title, content,
                room.getVideoTitle(), room.getVideoThumbnailUrl(), LocalDateTime.now(clock));
        log.info("시청방 알림 저장 roomId={} type={} count={}", room.getId(), type, createdCount);
        if (createdCount == 0) {
            return List.of();
        }

        // 3. 방금 저장한 알림을 CreatedNotification 목록으로 바꿔 반환
        return notificationRepository.findAllByRoomIdAndType(room.getId(), type).stream()
                .map(notification -> new CreatedNotification(
                        notification.getMember().getId(),
                        NotificationResponse.from(notification)))
                .toList();
    }
}
