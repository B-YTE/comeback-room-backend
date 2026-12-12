package com.comebackroom.domain.watchingroom.dto.query;

import com.comebackroom.domain.watchingroom.enums.RoomStatusFilter;
import com.comebackroom.domain.watchingroom.enums.RoomVisibilityFilter;

import java.time.LocalDateTime;

public record WatchingRoomSearchCondition(
        LocalDateTime now,
        RoomStatusFilter status,
        RoomVisibilityFilter visibility,
        String keyword,
        String normalizedKeyword
) {
}
