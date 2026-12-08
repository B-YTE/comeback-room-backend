package com.comebackroom.domain.watchingroom.event;

import java.util.Objects;

public record RoomDeletedEvent(Long roomId) {

    public RoomDeletedEvent {
        Objects.requireNonNull(roomId, "roomId는 필수입니다.");
    }
}
