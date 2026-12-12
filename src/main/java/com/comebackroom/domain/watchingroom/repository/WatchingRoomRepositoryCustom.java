package com.comebackroom.domain.watchingroom.repository;

import com.comebackroom.domain.watchingroom.dto.query.WatchingRoomSearchCondition;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomSort;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;

public interface WatchingRoomRepositoryCustom {

    List<Long> findJoinableRoomIds(LocalDateTime now);

    Page<WatchingRoom> searchRooms(WatchingRoomSearchCondition condition, RoomSort sort, Pageable pageable);

    List<Long> findFilteredRoomIds(WatchingRoomSearchCondition condition);

}
