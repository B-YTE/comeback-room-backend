package com.comebackroom.domain.watchingroom.dto.response;

import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomStatus;
import lombok.AccessLevel;
import lombok.Builder;

import java.time.LocalDateTime;
import java.util.List;

@Builder(access = AccessLevel.PROTECTED)
public record MyWatchingRoomListResponse(
        List<MyWatchingRoomResponse> rooms,
        Integer page,
        Integer size,
        Integer totalPages,
        Boolean hasNext
) {
    public static MyWatchingRoomListResponse of(
            List<MyWatchingRoomResponse> rooms,
            Integer page, Integer size, Integer totalPages, Boolean hasNext
    ) {
        return MyWatchingRoomListResponse.builder()
                .rooms(rooms)
                .page(page)
                .size(size)
                .totalPages(totalPages)
                .hasNext(hasNext)
                .build();
    }

    @Builder(access = AccessLevel.PROTECTED)
    public record MyWatchingRoomResponse(
            Long roomId,
            Boolean isPublic,
            String privateCode,
            String title,
            String videoTitle,
            String videoThumbnailUrl,
            Integer videoDurationSeconds,
            RoomStatus status,
            LocalDateTime startAt,
            Boolean deletable,
            List<String> tags
    ) {
        public static MyWatchingRoomResponse of(WatchingRoom room, List<String> tags, LocalDateTime now) {
            return MyWatchingRoomResponse.builder()
                    .roomId(room.getId())
                    .isPublic(room.getIsPublic())
                    .privateCode(room.getPrivateCode())
                    .title(room.getTitle())
                    .videoTitle(room.getVideoTitle())
                    .videoThumbnailUrl(room.getVideoThumbnailUrl())
                    .videoDurationSeconds(room.getVideoDurationSeconds())
                    .status(room.statusAt(now))
                    .startAt(room.getStartAt())
                    .deletable(room.isDeletableAt(now))
                    .tags(tags)
                    .build();
        }
    }
}
