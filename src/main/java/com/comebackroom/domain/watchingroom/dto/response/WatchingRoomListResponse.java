package com.comebackroom.domain.watchingroom.dto.response;

import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import com.comebackroom.domain.watchingroom.enums.RoomStatus;
import lombok.AccessLevel;
import lombok.Builder;

import java.time.LocalDateTime;
import java.util.List;

@Builder(access = AccessLevel.PROTECTED)
public record WatchingRoomListResponse(
        LocalDateTime serverTime,
        Integer totalElements,
        Integer watchingNow,
        List<WatchingRoomResponse> rooms,
        Integer page,
        Integer size,
        Boolean hasNext
) {
    public static WatchingRoomListResponse of(
            LocalDateTime now,
            long totalElements, long watchingNow,
            List<WatchingRoomResponse> rooms,
            Integer page, Integer size, Boolean hasNext
    ) {
        return WatchingRoomListResponse.builder()
                .serverTime(now)
                .totalElements(Math.toIntExact(totalElements))
                .watchingNow(Math.toIntExact(watchingNow))
                .rooms(rooms)
                .page(page)
                .size(size)
                .hasNext(hasNext)
                .build();
    }

    @Builder(access = AccessLevel.PROTECTED)
    public record WatchingRoomResponse(
            Long roomId,
            Boolean isPublic,
            String title,
            String videoTitle,
            String videoThumbnailUrl,
            Integer videoDurationSeconds,
            Host host,
            RoomStatus status,
            LocalDateTime startAt,
            LocalDateTime endAt,
            Integer currentParticipants,
            Integer maxParticipants,
            List<String> tags
    ) {
        public static WatchingRoomResponse of(
                WatchingRoom room, Profile hostProfile, long currentParticipants,
                List<String> tags, LocalDateTime now
        ) {
            return WatchingRoomResponse.builder()
                    .roomId(room.getId())
                    .isPublic(room.getIsPublic())
                    .title(room.getTitle())
                    .videoTitle(room.getVideoTitle())
                    .videoThumbnailUrl(room.getVideoThumbnailUrl())
                    .videoDurationSeconds(room.getVideoDurationSeconds())
                    .host(Host.from(room.getHost().getId(), hostProfile))
                    .status(room.statusAt(now))
                    .startAt(room.getStartAt())
                    .endAt(room.getEndedAt())
                    .currentParticipants(Math.toIntExact(currentParticipants))
                    .maxParticipants(room.getMaxParticipants())
                    .tags(tags)
                    .build();
        }

        @Builder(access = AccessLevel.PROTECTED)
        public record Host(Long memberId, String nickname, String profileImageUrl) {
            public static Host from(Long memberId, Profile profile) {
                String nickname = profile == null ? null : profile.getNickname();
                String profileImageUrl = profile == null ? null : profile.getProfileImageUrl();
                return Host.builder()
                        .memberId(memberId)
                        .nickname(nickname)
                        .profileImageUrl(profileImageUrl)
                        .build();
            }
        }
    }
}
