package com.comebackroom.domain.watchingroom.dto.response;

import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomStatus;
import lombok.AccessLevel;
import lombok.Builder;

import java.time.LocalDateTime;
import java.util.List;

@Builder(access = AccessLevel.PROTECTED)
public record WatchingHistoryListResponse(
        List<WatchingHistoryResponse> rooms,
        Integer page,
        Integer size,
        Integer totalPages,
        Boolean hasNext
        ) {
    public static WatchingHistoryListResponse of(
            List<WatchingHistoryResponse> rooms,
            Integer page, Integer size, Integer totalPages, Boolean hasNext
    ) {
        return WatchingHistoryListResponse.builder()
                .rooms(rooms)
                .page(page)
                .size(size)
                .totalPages(totalPages)
                .hasNext(hasNext)
                .build();
    }

    @Builder(access = AccessLevel.PROTECTED)
    public record WatchingHistoryResponse(
            Long roomId,
            Boolean isPublic,
            String title,
            String videoTitle,
            String videoThumbnailUrl,
            Integer videoDurationSeconds,
            RoomStatus status,
            LocalDateTime startAt,
            List<String> tags
    ) {
       public static WatchingHistoryResponse of(WatchingRoom room, List<String> tags, LocalDateTime now) {
           return WatchingHistoryResponse.builder()
                   .roomId(room.getId())
                   .isPublic(room.getIsPublic())
                   .title(room.getTitle())
                   .videoTitle(room.getVideoTitle())
                   .videoThumbnailUrl(room.getVideoThumbnailUrl())
                   .videoDurationSeconds(room.getVideoDurationSeconds())
                   .status(room.statusAt(now))
                   .startAt(room.getStartAt())
                   .tags(tags)
                   .build();
       }
    }
}
