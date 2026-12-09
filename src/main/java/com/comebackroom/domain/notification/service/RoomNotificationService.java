package com.comebackroom.domain.notification.service;

import com.comebackroom.domain.notification.dto.response.NotificationResponse;
import com.comebackroom.domain.notification.enums.NotificationType;
import com.comebackroom.domain.notification.repository.NotificationRepository;
import com.comebackroom.domain.notification.repository.NotificationSubscriptionRepository;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.event.RoomDeletedEvent;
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
    private final NotificationSubscriptionRepository notificationSubscriptionRepository;
    private final WatchingRoomRepository watchingRoomRepository;
    private final Clock clock;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public List<CreatedNotification> createRoomStartedNotifications(Long roomId) {
        WatchingRoom room = findRoom(roomId);
        return createForSubscribers(room, NotificationType.ROOM_STARTED,
                ROOM_STARTED_TITLE,
                ROOM_STARTED_CONTENT_FORMAT.formatted(room.getTitle()));
    }

    // 시청방 삭제 트랜잭션 안에서 방을 삭제하기 전에 호출된다
    @Transactional(propagation = Propagation.MANDATORY)
    public List<CreatedNotification> createRoomDeletedNotifications(RoomDeletedEvent event) {
        Long roomId = event.roomId();

        // 1. 신청자에게 ROOM_DELETED 알림 저장
        int createdCount = notificationRepository.insertForSubscribers(
                roomId,
                NotificationType.ROOM_DELETED.name(),
                ROOM_DELETED_TITLE_FORMAT.formatted(event.roomTitle()),
                ROOM_DELETED_CONTENT,
                event.videoTitle(),
                event.videoThumbnailUrl(),
                LocalDateTime.now(clock));

        // 2. 방금 저장한 알림을 SSE 전송 목록으로 변환
        List<CreatedNotification> createdNotifications = (createdCount == 0)
                ? List.of()
                : notificationRepository.findAllByRoomIdAndType(roomId, NotificationType.ROOM_DELETED).stream()
                .map(notification -> new CreatedNotification(
                        notification.getMember().getId(),
                        NotificationResponse.withoutRoom(notification)))
                .toList();

        // 3. 이 방을 가리키는 알림의 room_id를 NULL로
        int clearedCount = notificationRepository.clearRoomReference(roomId);

        // 4. 이 방의 알림 신청 삭제
        int deletedSubscriptionCount = notificationSubscriptionRepository.deleteAllInRoom(roomId);

        log.info("시청방 삭제 알림 처리 roomId={} created={} cleared={} deletedSubscriptions={}",
                roomId, createdCount, clearedCount, deletedSubscriptionCount);
        return createdNotifications;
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
