package com.comebackroom.domain.watchingroom.dto.query;

import com.comebackroom.domain.watchingroom.entity.WatchingRoom;

public record RoomWithParticipantCount(
        WatchingRoom room,
        Long totalParticipants
) {
}
