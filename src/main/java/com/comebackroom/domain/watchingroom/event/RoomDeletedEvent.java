package com.comebackroom.domain.watchingroom.event;

import com.comebackroom.domain.watchingroom.entity.WatchingRoom;

import java.util.Objects;

public record RoomDeletedEvent(
        Long roomId,
        String roomTitle,
        String videoTitle,
        String videoThumbnailUrl
) {

    public RoomDeletedEvent {
        Objects.requireNonNull(roomId, "roomId는 필수입니다.");
        Objects.requireNonNull(roomTitle, "roomTitle은 필수입니다.");
    }

    public static RoomDeletedEvent from(WatchingRoom room) {
        return new RoomDeletedEvent(
                room.getId(),
                room.getTitle(),
                room.getVideoTitle(),
                room.getVideoThumbnailUrl()
        );
    }
}
