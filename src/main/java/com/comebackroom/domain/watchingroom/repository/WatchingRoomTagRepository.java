package com.comebackroom.domain.watchingroom.repository;

import com.comebackroom.domain.watchingroom.entity.WatchingRoomTag;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface WatchingRoomTagRepository extends JpaRepository<WatchingRoomTag, Long> {
    List<WatchingRoomTag> findAllByRoomIdOrderByIdAsc(Long roomId);

    @Modifying
    @Query("DELETE FROM WatchingRoomTag t WHERE t.room.id = :roomId")
    int deleteAllByRoomId(@Param("roomId") Long roomId);
}
