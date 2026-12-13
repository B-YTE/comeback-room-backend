package com.comebackroom.domain.watchingroom.event;

import java.util.Objects;

public record RoomEndedEvent(Long roomId) {

    public RoomEndedEvent {
        Objects.requireNonNull(roomId, "roomId는 필수입니다.");
    }
}
