package com.comebackroom.domain.watchingroom.repository;

import com.comebackroom.domain.watchingroom.entity.WatchingRoomTag;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WatchingRoomTagRepository extends JpaRepository<WatchingRoomTag, Long> {
    List<WatchingRoomTag> findAllByRoomIdOrderByIdAsc(Long roomId);
}
