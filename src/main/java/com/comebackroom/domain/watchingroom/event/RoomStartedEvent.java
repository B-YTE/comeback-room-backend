package com.comebackroom.domain.watchingroom.event;

import java.util.Objects;

public record RoomStartedEvent(Long roomId) {

    public RoomStartedEvent {
        Objects.requireNonNull(roomId, "roomId는 필수입니다.");
    }
}
