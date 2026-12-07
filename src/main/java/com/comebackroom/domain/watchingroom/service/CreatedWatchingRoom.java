package com.comebackroom.domain.watchingroom.service;

import com.comebackroom.domain.watchingroom.entity.WatchingRoom;

import java.util.List;

public record CreatedWatchingRoom(
        WatchingRoom room,
        List<String> tagNames
) {
}
