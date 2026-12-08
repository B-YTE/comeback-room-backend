package com.comebackroom.domain.watchingroom.dto.response;

import com.comebackroom.domain.member.entity.Profile;
import com.comebackroom.domain.watchingroom.entity.WatchingRoom;
import lombok.AccessLevel;
import lombok.Builder;

import java.time.LocalDateTime;
import java.util.List;

public record PopularWatchingRoomListResponse(
        List<PopularWatchingRoomResponse> rooms
) {

    @Builder(access = AccessLevel.PROTECTED)
    public record PopularWatchingRoomResponse(
            Long roomId,
            String title,
            String videoTitle,
            String videoThumbnailUrl,
            Integer videoDurationSeconds,
            Host host,
            LocalDateTime startAt,
            LocalDateTime endAt,
            Integer totalParticipants
    ) {

        public record Host(
                Long memberId,
                String nickname,
                String profileImageUrl
        ) {
            public static Host of(Long memberId, Profile profile) {
                if (profile == null) {
                    return new Host(memberId, null, null);
                }
                return new Host(
                        memberId,
                        profile.getNickname(),
                        profile.getProfileImageUrl()
                );
            }
        }

        public static PopularWatchingRoomResponse of(
                WatchingRoom room, Profile hostProfile, int totalParticipants
        ) {
            return PopularWatchingRoomResponse.builder()
                    .roomId(room.getId())
                    .title(room.getTitle())
                    .videoTitle(room.getVideoTitle())
                    .videoThumbnailUrl(room.getVideoThumbnailUrl())
                    .videoDurationSeconds(room.getVideoDurationSeconds())
                    .host(Host.of(room.getHost().getId(), hostProfile))
                    .startAt(room.getStartAt())
                    .endAt(room.getEndedAt())
                    .totalParticipants(totalParticipants)
                    .build();
        }
    }

    public static PopularWatchingRoomListResponse of(
            List<PopularWatchingRoomResponse> responses
    ) {
        return new PopularWatchingRoomListResponse(responses);
    }
}
