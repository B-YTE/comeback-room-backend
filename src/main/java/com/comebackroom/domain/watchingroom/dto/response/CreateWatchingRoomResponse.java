package com.comebackroom.domain.watchingroom.dto.response;

import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomStatus;
import com.comebackroom.domain.watchingroom.service.CreatedWatchingRoom;
import lombok.AccessLevel;
import lombok.Builder;

import java.time.LocalDateTime;
import java.util.List;

@Builder(access = AccessLevel.PROTECTED)
public record CreateWatchingRoomResponse(
        Long roomId,
        String title,
        String videoUrl,
        String videoTitle,
        String videoThumbnailUrl,
        Integer videoDurationSeconds,
        Host host,
        Boolean isPublic,
        String privateCode,
        Integer maxParticipants,
        RoomStatus status,
        LocalDateTime startAt,
        LocalDateTime endAt,
        List<String> tags,
        LocalDateTime createdAt
) {
    public static CreateWatchingRoomResponse of(
            CreatedWatchingRoom createdRoom, String hostNickname
            ) {
        WatchingRoom room = createdRoom.room();
        return CreateWatchingRoomResponse.builder()
                .roomId(room.getId())
                .title(room.getTitle())
                .videoUrl(room.getVideoUrl())
                .videoTitle(room.getVideoTitle())
                .videoThumbnailUrl(room.getVideoThumbnailUrl())
                .videoDurationSeconds(room.getVideoDurationSeconds())
                .host(new Host(room.getHost().getId(), hostNickname))
                .isPublic(room.getIsPublic())
                .privateCode(room.getPrivateCode())
                .maxParticipants(room.getMaxParticipants())
                .status(room.getStatus())
                .startAt(room.getStartAt()).endAt(room.getEndedAt())
                .tags(createdRoom.tagNames())
                .createdAt(room.getCreatedAt())
                .build();
    }

    public record Host(Long memberId, String nickname){}
}
